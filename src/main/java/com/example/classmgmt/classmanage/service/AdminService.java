package com.example.classmgmt.classmanage.service;

import com.example.classmgmt.classmanage.entity.ClassModels.*;
import com.example.classmgmt.classmanage.entity.ClassSummary;
import com.example.classmgmt.classmanage.mapper.AdminMapper;
import com.example.classmgmt.classmanage.mapper.ManagementMapper;
import com.example.classmgmt.user.AvatarService;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminService {
    private final AdminMapper admin;
    private final ManagementMapper members;
    private final AvatarService avatars;
    private final Long superAdminId;
    private final Set<Long> legacyCreators;

    public AdminService(AdminMapper admin, ManagementMapper members, AvatarService avatars,
                        @Value("${classes.super-admin-id:}") Long superAdminId,
                        @Value("${classes.creator-ids:}") Set<Long> legacyCreators) {
        this.admin = admin;
        this.members = members;
        this.avatars = avatars;
        this.superAdminId = superAdminId;
        this.legacyCreators = legacyCreators;
    }

    public boolean isSuperAdmin(long id) {
        return superAdminId != null && superAdminId == id;
    }

    public boolean canCreate(long id) {
        // Once an administrator is configured the old allowlist must not override a revocation.
        return superAdminId == null ? legacyCreators.contains(id) : isSuperAdmin(id) || admin.granted(id);
    }

    public List<UserPermission> users() {
        return admin.users(superAdminId);
    }

    @Transactional
    public void deleteAccount(long userId, String confirmation) {
        if (isSuperAdmin(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "不能删除当前超级管理员账号。");
        }
        String account = admin.lockAccount(userId);
        if (account == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "注册账号不存在。");
        if (!account.equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "登录账号不匹配，请核对后再删除。");
        }

        // Lock in class ID order, including classes the creator has already left.
        for (Preview item : admin.lockAffectedClasses(userId)) {
            Long successor = admin.remainingAdmin(item.id(), userId);
            if (successor == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "请先在“班级管理”中为「" + item.name() + "」（编号 " + item.id() + "）指定另一名管理员。");
            }
            admin.transferCreator(item.id(), userId, successor);
        }
        admin.removeMemberships(userId);
        admin.deleteOwnApplications(userId);
        admin.clearReviewer(userId);
        admin.deleteInbox(userId);
        admin.revoke(userId);
        admin.deleteEmail(userId);
        admin.deleteBindings(userId);
        avatars.onAccountDeletion(userId);
        admin.deleteAccount(userId);
    }

    @Transactional
    public void setCreation(long userId, boolean allowed) {
        if (isSuperAdmin(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "超级管理员始终可以创建班级。");
        }
        if (admin.lockAccount(userId) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "注册账号不存在。");
        }
        if (allowed && !admin.granted(userId)) admin.grant(userId);
        if (!allowed) admin.revoke(userId);
    }

    public List<ClassSummary> classes() {
        return admin.classes();
    }

    public List<Member> roster(long classId) {
        return members.members(classId);
    }

    @Transactional
    public void setRole(long classId, long userId, String role) {
        if (members.lockClass(classId) == null) throw missingClass();
        String current = members.role(classId, userId);
        if (current == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该成员已不在班级中。");
        if (current.equals(role)) return;
        if ("ADMIN".equals(current) && members.adminCount(classId) <= 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请先指定另一名班级管理员。");
        }
        admin.setRole(classId, userId, role);
    }

    @Transactional
    public void dissolve(long classId, String confirmation) {
        String name = admin.lockName(classId);
        if (name == null) throw missingClass();
        if (!name.equals(confirmation)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "班级名称不匹配，请刷新页面并重新确认。");
        }
        admin.deleteApplications(classId);
        admin.deleteMessages(classId);
        admin.deleteMemberships(classId);
        admin.deleteClass(classId);
    }

    private ResponseStatusException missingClass() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "班级不存在或已解散。");
    }
}
