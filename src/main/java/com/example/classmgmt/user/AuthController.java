package com.example.classmgmt.user;

import com.example.classmgmt.user.AccountService.*;
import jakarta.servlet.http.*;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AccountService accounts;
    private final SessionService sessions;
    private final CurrentUser currentUser;
    private final AvatarService avatars;

    public AuthController(AccountService accounts, SessionService sessions, CurrentUser currentUser, AvatarService avatars) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.currentUser = currentUser;
        this.avatars = avatars;
    }

    @ModelAttribute
    void protect(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        if ("POST".equals(request.getMethod()))
            sessions.check(request.getSession(false), request.getHeader("X-CSRF-TOKEN"));
    }

    @GetMapping("/csrf")
    Map<String, Object> csrf(HttpSession session) {
        return Map.of("data", Map.of("token", sessions.token(session), "header", "X-CSRF-TOKEN"));
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Profile> register(@RequestBody Credentials input) {
        return Map.of("data", accounts.register(input));
    }

    @PostMapping("/register-and-login")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Profile> signup(@RequestBody Credentials input, HttpServletRequest request) {
        var profile = accounts.register(input);
        sessions.login(request, profile);
        return Map.of("data", profile);
    }

    @PostMapping("/login")
    Map<String, Profile> login(@RequestBody Credentials input, HttpServletRequest request) {
        var profile = accounts.authenticate(input);
        sessions.login(request, profile);
        return Map.of("data", profile);
    }

    @GetMapping("/me")
    Map<String, Profile> me() {
        return Map.of("data", accounts.find(currentUser.currentUserId()));
    }

    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Map<String, ?> uploadAvatar(@RequestParam("file") MultipartFile file) {
        String url = avatars.replace(currentUser.currentUserId(), file);
        return Map.of("data", Map.of("avatarUrl", url));
    }

    @PostMapping("/logout")
    Map<String, Boolean> logout(HttpSession session) {
        session.invalidate();
        return Map.of("data", true);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of(
                "code", HttpStatus.valueOf(e.getStatusCode().value()).name(), "message", e.getReason()));
    }
}
