package com.example.classmgmt.classmanage.controller;

import com.example.classmgmt.classmanage.entity.ClassModels.*;
import com.example.classmgmt.classmanage.entity.ClassSummary;
import com.example.classmgmt.classmanage.service.AdminService;
import com.example.classmgmt.user.CurrentUser;
import com.example.classmgmt.user.SessionService;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final CurrentUser current;
    private final SessionService sessions;
    private final AdminService admin;

    public AdminController(CurrentUser current, SessionService sessions, AdminService admin) {
        this.current = current;
        this.sessions = sessions;
        this.admin = admin;
    }

    // Require a real login on every endpoint, even when local demo identities are enabled.
    @ModelAttribute
    void protect(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        if (!admin.isSuperAdmin(current.currentUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有超级管理员可以执行此操作。");
        }
        if (!"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod())) {
            sessions.check(request.getSession(false), request.getHeader("X-CSRF-TOKEN"));
        }
    }

    record Creation(@NotNull Boolean allowed) {}
    record Membership(@NotNull @Pattern(regexp = "ADMIN|MEMBER") String role) {}
    record Confirmation(@NotBlank @Size(max = 80) String name) {}
    record AccountConfirmation(@NotBlank @Size(max = 32) String account) {}

    @GetMapping("/users")
    public Map<String, List<UserPermission>> users() {
        return Map.of("data", admin.users());
    }

    @DeleteMapping("/users/{id}")
    public Map<String, Boolean> deleteUser(@PathVariable @Positive long id,
                                           @Valid @RequestBody AccountConfirmation input) {
        admin.deleteAccount(id, input.account());
        return Map.of("data", true);
    }

    @PutMapping("/users/{id}/creation")
    public Map<String, Boolean> creation(@PathVariable @Positive long id, @Valid @RequestBody Creation input) {
        admin.setCreation(id, input.allowed());
        return Map.of("data", true);
    }

    @GetMapping("/classes")
    public Map<String, List<ClassSummary>> classes() {
        return Map.of("data", admin.classes());
    }

    @GetMapping("/classes/{id}/members")
    public Map<String, List<Member>> members(@PathVariable @Positive long id) {
        return Map.of("data", admin.roster(id));
    }

    @PutMapping("/classes/{id}/members/{userId}")
    public Map<String, Boolean> role(@PathVariable @Positive long id, @PathVariable @Positive long userId,
                                    @Valid @RequestBody Membership input) {
        admin.setRole(id, userId, input.role());
        return Map.of("data", true);
    }

    @DeleteMapping("/classes/{id}")
    public Map<String, Boolean> dissolve(@PathVariable @Positive long id, @Valid @RequestBody Confirmation input) {
        admin.dissolve(id, input.name());
        return Map.of("data", true);
    }
}
