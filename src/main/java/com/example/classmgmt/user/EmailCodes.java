package com.example.classmgmt.user;

import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

/** Short-lived, single-instance challenges. No codes are written to logs or the database. */
@Service
class EmailCodes {
    enum Purpose { BIND, UNBIND, RESET }
    private record Target(String email, Purpose purpose) {}
    record Owner(long userId, String version) {}
    private record Challenge(Purpose purpose, Owner owner, byte[] digest, Instant sent, int tries) {}
    private record Window(Instant start, int count) {}

    private final Clock clock;
    private final JavaMailSenderImpl sender;
    private final SecureRandom random = new SecureRandom();
    private final byte[] key = new byte[32];
    private final Map<Target,Challenge> codes = new HashMap<>();
    private final Map<String,Window> limits = new HashMap<>();
    private final ExecutorService queue = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(24), new ThreadPoolExecutor.AbortPolicy());

    EmailCodes(JavaMailSenderImpl sender, ObjectProvider<Clock> clocks) {
        this.sender = sender;
        clock = clocks.getIfAvailable(Clock::systemUTC);
        random.nextBytes(key);
    }

    @PreDestroy void close() { queue.shutdownNow(); }

    private byte[] digest(String email, String code) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal((email + ":" + code).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private ResponseStatusException busy() {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "发送过于频繁，请稍后再试。");
    }

    private Window increment(String key, int maximum, Instant now) {
        Window window = limits.getOrDefault(key, new Window(now, 0));
        if (window.count() >= maximum) throw busy();
        return new Window(window.start(), window.count() + 1);
    }

    private synchronized void reserve(String email, String ip, Challenge challenge) {
        Instant now = challenge.sent();
        limits.values().removeIf(w -> !now.isBefore(w.start().plusSeconds(3600)));
        codes.values().removeIf(c -> !now.isBefore(c.sent().plusSeconds(300)));
        for (Purpose purpose : Purpose.values()) {
            Challenge last = codes.get(new Target(email, purpose));
            if (last != null && now.isBefore(last.sent().plusSeconds(60))) throw busy();
        }
        var global = increment("global", 200, now);
        var source = increment("ip:" + ip, 30, now);
        var address = increment("email:" + email, 6, now);
        limits.put("global", global);
        limits.put("ip:" + ip, source);
        limits.put("email:" + email, address);
        codes.put(new Target(email, challenge.purpose()), challenge);
    }

    void send(String email, String ip, Purpose purpose, Owner owner) {
        if (!StringUtils.hasText(sender.getUsername()) || !StringUtils.hasText(sender.getPassword()))
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "QQ 邮件服务尚未配置，请联系管理员。");
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        var challenge = new Challenge(purpose, owner, digest(email, code), clock.instant(), 5);
        reserve(email, ip, challenge);
        if (purpose != Purpose.RESET) {
            if (!deliver(email, code, challenge))
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "验证码发送失败，请稍后重试或联系管理员检查 QQ 邮箱。");
            return;
        }
        // Use the same response and queue for known and unknown addresses.
        try {
            queue.execute(() -> {
                if (owner != null && !deliver(email, code, challenge))
                    org.slf4j.LoggerFactory.getLogger(EmailCodes.class).warn("密码重置邮件未发出，请检查 QQ SMTP 配置与网络。");
            });
        } catch (RejectedExecutionException ex) {
            invalidate(email, challenge);
            throw busy();
        }
    }

    private boolean deliver(String email, String code, Challenge challenge) {
        var mail = new SimpleMailMessage();
        String action = switch (challenge.purpose()) {
            case BIND -> "绑定邮箱";
            case UNBIND -> "解除邮箱绑定";
            case RESET -> "重置密码";
        };
        mail.setFrom(sender.getUsername());
        mail.setTo(email);
        mail.setSubject("班级人员信息管理系统 · " + action);
        mail.setText("你正在申请" + action + "。验证码为 " + code + "，5 分钟内有效，仅可使用一次。\n"
                + "请勿向他人透露验证码。如非本人操作，请忽略此邮件。");
        try {
            sender.send(mail);
            return true;
        } catch (MailException ex) {
            invalidate(email, challenge);
            return false;
        }
    }

    private synchronized void invalidate(String email, Challenge c) {
        var target = new Target(email, c.purpose());
        // Keep the cooldown, even on SMTP failure. Never disable a newer delivery.
        codes.computeIfPresent(target, (k, current) -> current.digest() == c.digest()
                ? new Challenge(c.purpose(), c.owner(), c.digest(), c.sent(), 0) : current);
    }

    synchronized void revokeForAddress(String email) {
        for (Purpose purpose : Purpose.values()) {
            Challenge challenge = codes.get(new Target(email, purpose));
            if (challenge != null) invalidate(email, challenge);
        }
    }

    synchronized void consume(String email, String code, Purpose purpose, Owner owner) {
        var target = new Target(email, purpose);
        Challenge c = codes.get(target);
        if (c != null && c.tries() > 0 && owner != null && owner.equals(c.owner())
                && clock.instant().isBefore(c.sent().plusSeconds(300))) {
            boolean valid = code != null && code.matches("[0-9]{6}")
                    && MessageDigest.isEqual(c.digest(), digest(email, code));
            // Keep a tombstone so consumption cannot bypass the resend cooldown.
            codes.put(target, new Challenge(purpose, owner, c.digest(), c.sent(), valid ? 0 : c.tries() - 1));
            if (valid) return;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "验证码不正确或已失效，请检查邮箱或重新获取。");
    }
}
