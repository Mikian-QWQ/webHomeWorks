package com.example.classmgmt.message.controller;

import com.example.classmgmt.classmanage.service.ClassSession;
import com.example.classmgmt.common.PageResult;
import com.example.classmgmt.message.entity.PushModels.PushView;
import com.example.classmgmt.message.service.PushService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/messages")
public class MessageController {
    private final ClassSession session;
    private final PushService pushes;

    public MessageController(ClassSession session, PushService pushes) {
        this.session = session;
        this.pushes = pushes;
    }

    @GetMapping("/mine")
    public ResponseEntity<Map<String, PageResult<PushView>>> mine(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        long actor = session.currentUserId();
        return ResponseEntity.ok()
            .header("Cache-Control", "no-store")
            .body(Map.of("data", pushes.mine(actor, page, size)));
    }

    @GetMapping
    public ResponseEntity<Map<String, PageResult<PushView>>> byClass(
            @RequestParam long classId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        long actor = session.currentUserId();
        return ResponseEntity.ok()
            .header("Cache-Control", "no-store")
            .body(Map.of("data", pushes.forClass(actor, classId, page, size)));
    }
}
