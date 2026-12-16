package com.example.classmgmt.classmanage.controller;

import com.example.classmgmt.classmanage.entity.ClassModels.*;
import com.example.classmgmt.classmanage.service.ClassService;
import com.example.classmgmt.classmanage.service.ClassSession;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/classes")
public class ClassController {
    private final ClassSession session;
    private final ClassService classes;

    public ClassController(ClassSession session, ClassService classes) {
        this.session = session;
        this.classes = classes;
    }

    record Context(Identity user, boolean canCreate, List<Identity> samples, String csrf) {}

    @GetMapping("/context")
    public ResponseEntity<Map<String, Context>> context() {
        Identity user = session.current();
        Context data = new Context(user, user != null && classes.canCreate(user.id()), session.samples(), session.token());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("data", data));
    }

    @GetMapping
    public Map<String, List<Classroom>> mine() {
        return Map.of("data", classes.mine(session.currentUserId()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Classroom> create(@Valid @RequestBody Settings settings,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        long actor = session.currentUserId();
        session.checkToken(token);
        return Map.of("data", classes.create(actor, settings));
    }

    @PatchMapping("/{id}")
    public Map<String, Boolean> edit(@PathVariable long id, @Valid @RequestBody Settings settings,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        long actor = session.currentUserId();
        session.checkToken(token);
        classes.edit(id, actor, settings);
        return Map.of("data", true);
    }

    @GetMapping("/{id}/members")
    public Map<String, List<Member>> members(@PathVariable long id) {
        return Map.of("data", classes.members(id, session.currentUserId()));
    }

    @DeleteMapping("/{id}/members/{userId}")
    public Map<String, Boolean> remove(@PathVariable long id, @PathVariable long userId,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        long actor = session.currentUserId();
        session.checkToken(token);
        classes.removeMember(id, actor, userId);
        return Map.of("data", true);
    }
}
