package com.example.classmgmt.classmanage.controller;

import com.example.classmgmt.classmanage.entity.ClassModels.*;
import com.example.classmgmt.classmanage.service.AdminService;
import com.example.classmgmt.classmanage.service.ClassService;
import com.example.classmgmt.classmanage.service.ClassSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/classes")
public class ClassController {
    private final ClassSession session;
    private final ClassService classes;
    private final AdminService admin;

    public ClassController(ClassSession session, ClassService classes, AdminService admin) {
        this.session = session;
        this.classes = classes;
        this.admin = admin;
    }

    record Context(Identity user, boolean canCreate, boolean superAdmin, List<Identity> samples, String csrf) {}

    @GetMapping("/context")
    public ResponseEntity<Map<String, Context>> context() {
        Identity user = session.current();
        boolean signedIn = user != null && session.signedIn();
        Context data = new Context(user, signedIn && admin.canCreate(user.id()),
            signedIn && admin.isSuperAdmin(user.id()), session.samples(), session.token());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("data", data));
    }

    @GetMapping
    public Map<String, List<Classroom>> mine() {
        return Map.of("data", classes.mine(session.currentUserId()));
    }

    @GetMapping("/{id}")
    public Map<String, Classroom> detail(@PathVariable @Positive long id) {
        return Map.of("data", classes.detail(id, session.currentUserId()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Classroom> create(@Valid @RequestBody Settings settings,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        long actor = session.currentUserId();
        if (!session.signedIn()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录。");
        session.checkToken(token);
        return Map.of("data", classes.create(actor, settings));
    }

    @PatchMapping("/{id}")
    public Map<String, Boolean> edit(@PathVariable @Positive long id, @Valid @RequestBody SettingsPatch settings,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        long actor = session.currentUserId();
        session.checkToken(token);
        classes.edit(id, actor, settings);
        return Map.of("data", true);
    }

    @GetMapping("/{id}/members")
    public Map<String, List<Member>> members(@PathVariable @Positive long id) {
        return Map.of("data", classes.members(id, session.currentUserId()));
    }

    @DeleteMapping("/{id}/membership")
    public Map<String, Boolean> leave(@PathVariable @Positive long id,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        long actor = session.currentUserId();
        session.checkToken(token);
        classes.leave(id, actor);
        return Map.of("data", true);
    }

    @DeleteMapping("/{id}/members/{userId}")
    public Map<String, Boolean> remove(@PathVariable @Positive long id, @PathVariable @Positive long userId,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        long actor = session.currentUserId();
        session.checkToken(token);
        classes.removeMember(id, actor, userId);
        return Map.of("data", true);
    }
}
