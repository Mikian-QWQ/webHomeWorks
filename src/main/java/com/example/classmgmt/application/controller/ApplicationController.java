package com.example.classmgmt.application.controller;

import com.example.classmgmt.application.entity.ApplicationModels.ApplyRequest;
import com.example.classmgmt.application.entity.ApplicationModels.ApplicationView;
import com.example.classmgmt.application.entity.ApplicationModels.DecisionRequest;
import com.example.classmgmt.application.entity.ApplicationModels.Submitted;
import com.example.classmgmt.application.service.ApplicationService;
import com.example.classmgmt.classmanage.entity.ClassModels.Preview;
import com.example.classmgmt.classmanage.service.ClassSession;
import com.example.classmgmt.common.PageResult;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/applications")
public class ApplicationController {
    private final ClassSession session;
    private final ApplicationService applications;

    public ApplicationController(ClassSession session, ApplicationService applications) {
        this.session = session;
        this.applications = applications;
    }

    @GetMapping("/preview")
    public Map<String, Preview> preview(@RequestParam String inviteCode) {
        session.currentUserId();
        return Map.of("data", applications.preview(inviteCode));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Submitted> apply(@Valid @RequestBody ApplyRequest request,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        long actor = session.currentUserId();
        session.checkToken(token);
        return Map.of("data", applications.apply(actor, request.inviteCode()));
    }

    @GetMapping("/mine")
    public Map<String, List<ApplicationView>> mine() {
        return Map.of("data", applications.mine(session.currentUserId()));
    }

    @GetMapping
    public ResponseEntity<Map<String, PageResult<ApplicationView>>> list(
            @RequestParam long classId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        long actor = session.currentUserId();
        return ResponseEntity.ok()
            .header("Cache-Control", "no-store")
            .body(Map.of("data", applications.listForAdmin(actor, classId, status, page, size)));
    }

    @PatchMapping("/{id}")
    public Map<String, ApplicationView> review(@PathVariable long id,
            @Valid @RequestBody DecisionRequest request,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        long actor = session.currentUserId();
        session.checkToken(token);
        return Map.of("data", applications.review(actor, id, request.decision(), request.reason()));
    }
}
