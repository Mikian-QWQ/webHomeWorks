package com.example.classmgmt.user;

import com.example.classmgmt.user.AccountService.*;
import jakarta.servlet.http.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GithubAuthService {
    private static final String FLOW = "github.flow";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final GithubClient client;
    private final ThirdPartyAccountService accounts;
    private final SessionService sessions;
    private final Clock clock;

    public GithubAuthService(GithubClient client, ThirdPartyAccountService accounts,
                             SessionService sessions, ObjectProvider<Clock> clocks) {
        this.client = client;
        this.accounts = accounts;
        this.sessions = sessions;
        this.clock = clocks.getIfAvailable(Clock::systemUTC);
    }

    private static String random() {
        var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String challenge(String verifier) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    // Exactly one active challenge per anonymous session. Never hold the session lock over GitHub I/O.
    private static class Device {
        final String ticket = random();
        final String code;
        final Instant expiry;
        Instant next;
        int interval;
        boolean polling;

        Device(GithubClient.Device result, Instant now) {
            code = result.deviceCode();
            expiry = now.plusSeconds(result.expiresIn());
            interval = result.interval();
            next = now.plusSeconds(interval);
        }
    }

    private record OAuth(String state, String verifier, Instant expiry) {}
    private record Pending(GithubClient.Identity identity, Instant expiry, int attempts) {}
    record Status(String status, int interval) {
        Status(String status) { this(status, 0); }
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "授权已取消或已失效，请重新发起。");
    }

    private void ensureGuest(HttpSession session) {
        if (session.getAttribute(CurrentUser.KEY) != null) throw invalid();
        if (!client.available()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "GitHub 登录暂未配置，请使用账号密码登录。");
    }

    Map<String,Object> start(HttpSession session) {
        ensureGuest(session);
        Object request = new Object();
        session.setAttribute(FLOW, request);
        var info = client.start();
        var device = new Device(info, clock.instant());
        synchronized (session) {
            if (session.getAttribute(FLOW) != request) throw invalid();
            session.setAttribute(FLOW, device);
        }
        return Map.of("ticketId", device.ticket, "userCode", info.userCode(),
                "verificationUri", info.verificationUri(), "expiresIn", info.expiresIn(),
                "interval", info.interval(), "status", "PENDING");
    }

    private Device device(HttpSession session, String ticket) {
        if (session.getAttribute(FLOW) instanceof Device d && d.ticket.equals(ticket)) return d;
        throw invalid();
    }

    void cancel(HttpSession session, String ticket) {
        synchronized (session) {
            if (ticket != null) device(session, ticket);
            session.removeAttribute(FLOW);
        }
    }

    Status poll(HttpServletRequest request, String ticket) {
        var session = request.getSession(false);
        Device d;
        synchronized (session) {
            d = device(session, ticket);
            if (!clock.instant().isBefore(d.expiry)) return finish(session, "EXPIRED");
            if (d.polling || clock.instant().isBefore(d.next)) return new Status("PENDING", d.interval);
            d.polling = true;
            d.next = clock.instant().plusSeconds(d.interval);
        }
        try {
            var result = client.poll(d.code);
            synchronized (session) {
                if (device(session, ticket) != d) throw invalid();
                if (!clock.instant().isBefore(d.expiry)) return finish(session, "EXPIRED");
                if (result.identity() != null) return resolve(request, session, result.identity());
                return switch (result.error()) {
                    case "authorization_pending" -> new Status("PENDING", d.interval);
                    case "slow_down" -> {
                        d.interval += 5;
                        d.next = clock.instant().plusSeconds(d.interval);
                        yield new Status("PENDING", d.interval);
                    }
                    case "expired_token" -> finish(session, "EXPIRED");
                    case "access_denied" -> finish(session, "DENIED");
                    default -> throw new RestClientException("GitHub 授权失败");
                };
            }
        } finally {
            synchronized (session) { d.polling = false; }
        }
    }

    private Status finish(HttpSession session, String status) {
        session.removeAttribute(FLOW);
        return new Status(status);
    }

    URI authorize(HttpSession session) {
        ensureGuest(session);
        var flow = new OAuth(random(), random(), clock.instant().plusSeconds(600));
        session.setAttribute(FLOW, flow);
        return client.authorize(flow.state(), challenge(flow.verifier()));
    }

    Status callback(HttpServletRequest request, String state, String code, String error) {
        var session = request.getSession(false);
        if (session == null) throw invalid();
        OAuth flow;
        Object exchanging = new Object();
        synchronized (session) {
            if (!(session.getAttribute(FLOW) instanceof OAuth current) || !current.state().equals(state))
                throw invalid();
            flow = current;
            if (!clock.instant().isBefore(flow.expiry())) return finish(session, "EXPIRED");
            if (error != null || code == null || code.isBlank()) return finish(session, "DENIED");
            session.setAttribute(FLOW, exchanging);
        }
        var identity = client.callback(code, flow.verifier());
        synchronized (session) {
            if (session.getAttribute(FLOW) != exchanging) throw invalid();
            if (!clock.instant().isBefore(flow.expiry())) return finish(session, "EXPIRED");
            return resolve(request, session, identity);
        }
    }

    private Status resolve(HttpServletRequest request, HttpSession session, GithubClient.Identity identity) {
        session.removeAttribute(FLOW);
        var userId = accounts.lookup(identity);
        if (userId == null) {
            session.setAttribute(FLOW, new Pending(identity, clock.instant().plusSeconds(600), 0));
            return new Status("NEED_BIND");
        }
        sessions.login(request, userId);
        return new Status("LOGGED_IN");
    }

    private Pending pending(HttpSession session) {
        if (session != null && session.getAttribute(FLOW) instanceof Pending p) {
            if (clock.instant().isBefore(p.expiry()) && p.attempts() < 5) return p;
            session.removeAttribute(FLOW);
        }
        throw new ResponseStatusException(HttpStatus.GONE, "绑定已失效，请重新扫码。");
    }

    String pendingLogin(HttpSession session) {
        return pending(session).identity().login();
    }

    Profile bind(HttpServletRequest request, Credentials input, boolean create) {
        var session = request.getSession(false);
        synchronized (session) {
            var p = pending(session);
            session.setAttribute(FLOW, new Pending(p.identity(), p.expiry(), p.attempts() + 1));
            var profile = accounts.bind(p.identity(), input, create);
            // The transactional service has committed before any login credentials are issued.
            sessions.login(request, profile.id());
            return profile;
        }
    }
}
