package com.example.classmgmt.notice;

import com.example.classmgmt.classmanage.service.ClassSession;
import com.example.classmgmt.notice.NoticeModels.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notices")
public class NoticeController {
    private final ClassSession session;
    private final NoticeService service;

    public NoticeController(ClassSession session, NoticeService service) {
        this.session = session;
        this.service = service;
    }

    @ModelAttribute
    void preventSharedCache(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    private long writer(HttpServletRequest request) {
        long actor = session.currentUserId();
        session.checkToken(request.getHeader("X-CSRF-TOKEN"));
        return actor;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Detail> publish(HttpServletRequest request, @Valid @RequestBody Publish data) {
        return Map.of("data", service.publish(writer(request), data));
    }

    @GetMapping
    public Map<String, Page> list(@RequestParam long classId, @RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="10") int size, @RequestParam(defaultValue="false") boolean unread) {
        return Map.of("data", service.list(session.currentUserId(), classId, page, size, unread));
    }

    @GetMapping("/{id}")
    public Map<String, Detail> detail(@PathVariable long id) {
        return Map.of("data", service.detail(session.currentUserId(), id));
    }

    @PutMapping("/{id}")
    public Map<String, Detail> edit(@PathVariable long id, HttpServletRequest request,
                                     @Valid @RequestBody Edit data) {
        return Map.of("data", service.edit(writer(request), id, data));
    }

    @DeleteMapping("/{id}")
    public Map<String, Boolean> delete(@PathVariable long id, HttpServletRequest request) {
        service.delete(writer(request), id);
        return Map.of("data", true);
    }

    @PutMapping("/{id}/read")
    public Map<String, Boolean> read(@PathVariable long id, HttpServletRequest request) {
        service.markRead(writer(request), id);
        return Map.of("data", true);
    }

    @GetMapping("/{id}/replies")
    public Map<String, List<Reply>> replies(@PathVariable long id) {
        return Map.of("data", service.replies(session.currentUserId(), id));
    }

    @PostMapping("/{id}/replies")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Reply> reply(@PathVariable long id, HttpServletRequest request,
                                    @Valid @RequestBody Comment data) {
        return Map.of("data", service.reply(writer(request), id, data));
    }
}
