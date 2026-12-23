package com.example.classmgmt.classmanage.service;

import com.example.classmgmt.classmanage.entity.ClassModels.*;
import com.example.classmgmt.classmanage.mapper.ManagementMapper;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClassService {
    private static final String SYMBOLS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final SecureRandom random = new SecureRandom();
    private final ManagementMapper mapper;
    private final AdminService admin;

    public ClassService(ManagementMapper mapper, AdminService admin) {
        this.mapper = mapper;
        this.admin = admin;
    }

    public List<Classroom> mine(long userId) {
        return mapper.mine(userId);
    }

    public Classroom detail(long classId, long actor) {
        Classroom result = mapper.detail(classId, actor);
        if (result == null) throw forbidden();
        return result;
    }

    public Optional<Preview> findByInviteCode(String code) {
        if (code == null || code.isBlank()) return Optional.empty();
        return Optional.ofNullable(mapper.preview(code.strip().toUpperCase(Locale.ROOT)));
    }

    public boolean isAdmin(Long classId, Long userId) {
        return classId != null && userId != null && "ADMIN".equals(mapper.role(classId, userId));
    }

    public boolean isMember(Long classId, Long userId) {
        return classId != null && userId != null && mapper.role(classId, userId) != null;
    }

    // Only for internal notification delivery. Never expose a class-wide ID list anonymously.
    public List<Long> memberIds(long classId) {
        return mapper.memberIds(classId);
    }

    private String newCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 8; i++) code.append(SYMBOLS.charAt(random.nextInt(SYMBOLS.length())));
        return code.toString();
    }

    @Transactional
    public Classroom create(long actor, Settings settings) {
        if (!admin.canCreate(actor)) throw forbidden();
        for (int attempt = 0; attempt < 5; attempt++) {
            String code = newCode();
            try {
                mapper.insertClass(settings, code, actor);
            } catch (DuplicateKeyException collision) {
                continue;
            }
            long id = mapper.preview(code).id();
            mapper.insertMember(id, actor, "ADMIN");
            return new Classroom(id, settings.name(), settings.description(), "ADMIN", code);
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "暂时无法分配邀请码，请重试。");
    }

    @Transactional
    public void edit(long classId, long actor, SettingsPatch settings) {
        requireAdminForUpdate(classId, actor);
        mapper.update(classId, settings);
    }

    @Transactional(readOnly = true)
    public List<Member> members(long classId, long actor) {
        if (!isMember(classId, actor)) throw forbidden();
        return mapper.members(classId);
    }

    // Approval calls this in the same transaction. Lock the class before any membership change.
    @Transactional
    public void addMember(Long classId, Long userId) {
        if (mapper.lockClass(classId) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "班级不存在。");
        mapper.joinIfAbsent(classId, userId);
    }

    @Transactional
    public void removeMember(long classId, long actor, long target) {
        requireAdminForUpdate(classId, actor);
        String role = mapper.role(classId, target);
        if (role == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该成员已不在班级中。");
        if ("ADMIN".equals(role) && mapper.adminCount(classId) <= 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "班级必须保留至少一名管理员。");
        }
        mapper.remove(classId, target);
    }

    @Transactional
    public void leave(long classId, long actor) {
        if (mapper.lockClass(classId) == null) throw forbidden();
        String role = mapper.role(classId, actor);
        if (role == null) throw forbidden();
        if (!"MEMBER".equals(role)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请先由超级管理员将你的角色调整为普通成员。");
        }
        mapper.remove(classId, actor);
    }

    private void requireAdminForUpdate(long classId, long actor) {
        if (mapper.lockClass(classId) == null || !isAdmin(classId, actor)) throw forbidden();
    }

    private ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "你没有执行此操作的班级权限。");
    }
}
