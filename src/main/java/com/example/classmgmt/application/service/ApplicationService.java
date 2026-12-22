package com.example.classmgmt.application.service;

import com.example.classmgmt.application.entity.ApplicationModels.ApplicationRow;
import com.example.classmgmt.application.entity.ApplicationModels.ApplicationView;
import com.example.classmgmt.application.entity.ApplicationModels.Submitted;
import com.example.classmgmt.application.mapper.ApplicationMapper;
import com.example.classmgmt.classmanage.entity.ClassModels.Preview;
import com.example.classmgmt.classmanage.service.ClassService;
import com.example.classmgmt.common.ApiException;
import com.example.classmgmt.common.PageResult;
import com.example.classmgmt.message.service.PushService;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApplicationService {
    private static final Set<String> DECISIONS = Set.of("APPROVED", "REJECTED");
    private static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "REJECTED");

    private final ApplicationMapper mapper;
    private final ClassService classes;
    private final PushService pushes;

    public ApplicationService(ApplicationMapper mapper, ClassService classes, PushService pushes) {
        this.mapper = mapper;
        this.classes = classes;
        this.pushes = pushes;
    }

    @Transactional(readOnly = true)
    public Preview preview(String inviteCode) {
        return findClass(inviteCode);
    }

    @Transactional
    public Submitted apply(long userId, String inviteCode) {
        Preview preview = findClass(inviteCode);
        if (classes.isMember(preview.id(), userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_MEMBER", "你已经在该班级中，无需重复申请。");
        }
        String pendingKey = preview.id() + ":" + userId;
        if (mapper.findPendingByKey(pendingKey) != null) {
            throw new ApiException(HttpStatus.CONFLICT, "PENDING_EXISTS", "你已有一条待审核的申请，请等待管理员处理。");
        }
        try {
            mapper.insertPending(preview.id(), userId, pendingKey);
        } catch (DuplicateKeyException duplicate) {
            throw new ApiException(HttpStatus.CONFLICT, "PENDING_EXISTS", "你已有一条待审核的申请，请等待管理员处理。");
        }
        ApplicationRow row = mapper.findPendingByKey(pendingKey);
        if (row == null) {
            throw new IllegalStateException("申请已保存但未能重新读取。");
        }
        return new Submitted(row.id(), preview.id(), preview.name(), row.status(), row.createdAt());
    }

    @Transactional(readOnly = true)
    public List<ApplicationView> mine(long userId) {
        return mapper.listMine(userId);
    }

    @Transactional(readOnly = true)
    public PageResult<ApplicationView> listForAdmin(long actorId, long classId, String status, int page, int size) {
        if (!classes.isAdmin(classId, actorId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_CLASS_ADMIN", "只有本班管理员可以查看入班申请。");
        }
        String filter = normalizeStatus(status);
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = (safePage - 1) * safeSize;
        List<ApplicationView> items = mapper.listByClass(classId, filter, safeSize, offset);
        long total = mapper.countByClass(classId, filter);
        return new PageResult<>(items, total, safePage, safeSize);
    }

    /**
     * 审批通过时，状态更新、加入成员和写入推送任务必须落在同一个事务中。
     * 推送在事务提交后由 PushService 的 afterCommit 回调发送，因此渠道失败不会回滚审核。
     */
    @Transactional
    public ApplicationView review(long actorId, long applicationId, String decision, String reason) {
        String target = decision == null ? "" : decision.strip().toUpperCase(Locale.ROOT);
        if (!DECISIONS.contains(target)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DECISION", "审核结果只能是 APPROVED 或 REJECTED。");
        }
        ApplicationRow row = mapper.findById(applicationId);
        if (row == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "APPLICATION_NOT_FOUND", "申请记录不存在。");
        }
        if (!classes.isAdmin(row.classId(), actorId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_CLASS_ADMIN", "只有本班管理员可以审核该申请。");
        }
        String note = reason == null ? "" : reason.strip();
        if ("REJECTED".equals(target) && note.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "拒绝申请时必须填写原因。");
        }
        if (note.length() > 255) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REASON_TOO_LONG", "审核原因最多 255 字。");
        }
        if (!"PENDING".equals(row.status())) {
            if (target.equals(row.status())) {
                // 重复点击且结果一致：返回当前记录，不重复加人、不重复创建推送任务。
                return mapper.findView(applicationId);
            }
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_REVIEWED",
                "该申请已审核为 " + row.status() + "，不能再次修改。");
        }

        int changed = mapper.decide(applicationId, target, actorId, note.isEmpty() ? null : note);
        if (changed == 0) {
            ApplicationRow current = mapper.findById(applicationId);
            if (current != null && target.equals(current.status())) {
                return mapper.findView(applicationId);
            }
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_REVIEWED", "该申请已被其他人处理，请刷新后查看。");
        }
        if ("APPROVED".equals(target)) {
            classes.addMember(row.classId(), row.applicantId());
        }
        ApplicationView view = mapper.findView(applicationId);
        pushes.enqueueApplicationResult(applicationId, row.classId(), row.applicantId(), view.className(),
            target, note.isEmpty() ? null : note);
        return view;
    }

    private Preview findClass(String inviteCode) {
        if (inviteCode == null || inviteCode.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INVITE_CODE", "请输入班级邀请码。");
        }
        return classes.findByInviteCode(inviteCode).orElseThrow(() ->
            new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INVITE_CODE", "邀请码无效，请核对后重试。"));
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String value = status.strip().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(value)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS", "状态只能是 PENDING、APPROVED 或 REJECTED。");
        }
        return value;
    }
}
