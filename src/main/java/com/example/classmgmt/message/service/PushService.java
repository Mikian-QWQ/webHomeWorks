package com.example.classmgmt.message.service;

import com.example.classmgmt.classmanage.service.ClassService;
import com.example.classmgmt.common.ApiException;
import com.example.classmgmt.common.PageResult;
import com.example.classmgmt.message.channel.PushChannel;
import com.example.classmgmt.message.channel.SendResult;
import com.example.classmgmt.message.channel.SendResult.Outcome;
import com.example.classmgmt.message.entity.PushModels.PushTask;
import com.example.classmgmt.message.entity.PushModels.PushView;
import com.example.classmgmt.message.mapper.PushMapper;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 入班审核结果通知与公告提醒共用的一套推送服务。
 *
 * <p>任务在业务事务内写入 push_log，事务提交后才真正调用渠道；渠道明确失败时有限次重试，
 * 结果未知时标记为 UNKNOWN 并等待人工核对回执。</p>
 */
@Service
public class PushService {
    public static final String EVENT_APPLICATION_RESULT = "APPLICATION_RESULT";
    public static final String EVENT_NOTICE = "NOTICE";
    private static final Logger log = LoggerFactory.getLogger(PushService.class);

    private final PushMapper mapper;
    private final ClassService classes;
    private final PushTransaction transactions;
    private final Map<String, PushChannel> channels;
    private final String defaultChannel;
    private final int maxAttempts;
    private final long retryDelaySeconds;
    private final Set<Long> allowedRecipients;

    public PushService(PushMapper mapper, ClassService classes, PushTransaction transactions,
                       List<PushChannel> channelList,
                       @Value("${push.channel:SIMULATED}") String channel,
                       @Value("${push.max-attempts:3}") int maxAttempts,
                       @Value("${push.retry-delay-seconds:60}") long retryDelaySeconds,
                       @Value("${push.allowed-recipient-ids:}") String allowedRecipientIds) {
        this.mapper = mapper;
        this.classes = classes;
        this.transactions = transactions;
        this.channels = channelList.stream().collect(Collectors.toMap(
            item -> item.name().toUpperCase(Locale.ROOT), Function.identity()));
        this.defaultChannel = channel == null ? "SIMULATED" : channel.strip().toUpperCase(Locale.ROOT);
        if (!channels.containsKey(defaultChannel)) {
            throw new IllegalStateException("未知的推送渠道 " + defaultChannel + "，可选值：" + channels.keySet());
        }
        this.maxAttempts = Math.max(maxAttempts, 1);
        this.retryDelaySeconds = Math.max(retryDelaySeconds, 0);
        this.allowedRecipients = parseIds(allowedRecipientIds);
    }

    /**
     * 审核通过或拒绝后调用。调用方处于 ApplicationService.review 事务中时，任务与审核一起提交或回滚。
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public Long enqueueApplicationResult(long applicationId, long classId, long applicantId,
                                         String className, String decision, String reason) {
        boolean approved = "APPROVED".equals(decision);
        String title = approved ? "入班申请已通过" : "入班申请未通过";
        String note = reason == null || reason.isBlank() ? "" : reason;
        String content = approved
            ? "你加入班级「" + className + "」的申请已通过。" + (note.isEmpty() ? "" : " 审核备注：" + note)
            : "你加入班级「" + className + "」的申请未通过。原因：" + note;
        return enqueue(EVENT_APPLICATION_RESULT, applicationId, classId, applicantId, title, content);
    }

    /**
     * 供公告模块调用：在公告所属班级里给每名成员创建一条提醒。
     * 应在公告保存事务内调用；重复事件不会重复创建任务。
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void queueNotice(long classId, long noticeId) {
        queueNotice(classId, noticeId, "班级有新公告", "班级发布了新公告，请登录系统查看。");
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void queueNotice(long classId, long noticeId, String title, String content) {
        List<Long> recipients = classes.memberIds(classId);
        for (Long recipient : recipients) {
            enqueue(EVENT_NOTICE, noticeId, classId, recipient, title, content);
        }
    }

    private Long enqueue(String eventType, long eventId, long classId, long recipientId,
                         String title, String content) {
        if (!allowedRecipients.isEmpty() && !"SIMULATED".equals(defaultChannel)
            && !allowedRecipients.contains(recipientId)) {
            log.info("推送测试名单未包含收件人，跳过往外发送 event={}:{} recipient={}",
                eventType, eventId, recipientId);
            return null;
        }
        String dedupeKey = eventType + ":" + eventId + ":" + recipientId + ":" + defaultChannel;
        PushTask existing = mapper.findByDedupeKey(dedupeKey);
        if (existing != null) {
            return existing.id();
        }
        try {
            mapper.insert(eventType, eventId, classId, recipientId, defaultChannel,
                truncate(title, 120), truncate(content, 500), dedupeKey);
        } catch (DuplicateKeyException duplicate) {
            PushTask raced = mapper.findByDedupeKey(dedupeKey);
            if (raced != null) {
                return raced.id();
            }
            throw duplicate;
        }
        PushTask created = mapper.findByDedupeKey(dedupeKey);
        if (created == null) {
            throw new IllegalStateException("推送任务保存后未能重新读取。");
        }
        afterCommit(() -> dispatchSafely(created.id()));
        return created.id();
    }

    private void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }

    private void dispatchSafely(long taskId) {
        try {
            dispatch(taskId);
        } catch (RuntimeException error) {
            log.warn("推送任务发送异常 task={}", taskId, error);
        }
    }

    /**
     * 先用独立事务占用任务并提交，再调用渠道，最后用另一个独立事务记录结果。
     * 这样定时任务和请求线程不会重复发送同一任务，进程中断后也不会把 SENDING 当作待发送。
     */
    public void dispatch(long taskId) {
        PushTask task = transactions.claim(taskId);
        if (task == null) {
            return;
        }
        PushChannel channel = channels.get(task.channel().toUpperCase(Locale.ROOT));
        if (channel == null) {
            finishFailure(task, "未找到推送渠道：" + task.channel());
            return;
        }
        SendResult result;
        try {
            result = channel.send(task);
            if (result == null) {
                result = SendResult.unknown("渠道没有返回发送结果。");
            }
        } catch (RuntimeException error) {
            result = SendResult.unknown("渠道调用异常，发送结果未知。");
        }
        SendResult finalResult = result;
        switch (result.outcome()) {
            case ACCEPTED -> transactions.run(() ->
                mapper.markAccepted(task.id(), truncate(finalResult.receipt(), 128)));
            case FAILED -> transactions.run(() -> finishFailure(task, finalResult.error()));
            case UNKNOWN -> transactions.run(() -> mapper.markUnknown(task.id(), truncate(
                finalResult.error() == null ? "发送结果未知。" : finalResult.error(), 255)));
            default -> transactions.run(() -> mapper.markUnknown(task.id(), "渠道返回了无法识别的结果。"));
        }
    }

    private void finishFailure(PushTask task, String error) {
        String message = truncate(error == null || error.isBlank() ? "渠道未受理。" : error, 255);
        if (task.attempts() >= maxAttempts) {
            mapper.markFailed(task.id(), message);
            return;
        }
        LocalDateTime next = LocalDateTime.now().plusSeconds(retryDelaySeconds * task.attempts());
        mapper.markRetry(task.id(), message, next);
    }

    /**
     * 定时重试明确失败的任务，并清理进程中断后遗留的 SENDING 任务。
     * UNKNOWN 不在此列，必须核对渠道回执后再人工决定是否重发。
     */
    @Scheduled(initialDelayString = "${push.retry-initial-delay-ms:60000}",
        fixedDelayString = "${push.retry-interval-ms:60000}")
    public void retryDue() {
        try {
            mapper.markStaleSendingUnknown(LocalDateTime.now().minusMinutes(5));
            for (Long id : mapper.findDueIds(maxAttempts, 50)) {
                try {
                    dispatch(id);
                } catch (RuntimeException error) {
                    log.warn("推送任务重试异常 task={}", id, error);
                }
            }
        } catch (DataAccessException unavailable) {
            log.debug("推送重试跳过：push_log 暂不可用");
        }
    }

    @Transactional(readOnly = true)
    public PageResult<PushView> mine(long userId, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = (safePage - 1) * safeSize;
        return new PageResult<>(mapper.listMine(userId, safeSize, offset),
            mapper.countMine(userId), safePage, safeSize);
    }

    @Transactional(readOnly = true)
    public PageResult<PushView> forClass(long actorId, long classId, int page, int size) {
        if (!classes.isAdmin(classId, actorId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_CLASS_ADMIN", "只有本班管理员可以查看班级推送记录。");
        }
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = (safePage - 1) * safeSize;
        return new PageResult<>(mapper.listByClass(classId, safeSize, offset),
            mapper.countByClass(classId), safePage, safeSize);
    }

    private static Set<Long> parseIds(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(value.split("[,\\s]+"))
            .filter(item -> !item.isBlank())
            .map(item -> {
                try {
                    return Long.parseLong(item.strip());
                } catch (NumberFormatException invalid) {
                    throw new IllegalStateException("push.allowed-recipient-ids 只能包含数字编号。");
                }
            })
            .collect(Collectors.toUnmodifiableSet());
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
