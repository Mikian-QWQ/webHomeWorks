package com.example.classmgmt.user;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    // Same server-side token as ClassSession in the class-management module.
    private static final String CSRF = "class.csrf";
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final String dummyHash = bcrypt.encode(UUID.randomUUID().toString());
    private final JdbcTemplate db;
    private final CurrentUser currentUser;

    public AuthController(JdbcTemplate db, CurrentUser currentUser) {
        this.db = db;
        this.currentUser = currentUser;
    }

    record Credentials(String account, String password, String displayName) {}
    record Profile(long id, String account, String displayName) {}
    private record LoginRow(Profile profile, String hash) {}

    @ModelAttribute
    void protect(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        if ("POST".equals(request.getMethod())) {
            var session = request.getSession(false);
            String token = request.getHeader("X-CSRF-TOKEN");
            if (session == null || token == null || !token.equals(session.getAttribute(CSRF))) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "会话已变化，请刷新后重试");
            }
        }
    }

    @GetMapping("/csrf")
    Map<String, Object> csrf(HttpSession session) {
        if (session.getAttribute(CSRF) == null) session.setAttribute(CSRF, UUID.randomUUID().toString());
        return Map.of("data", Map.of("token", session.getAttribute(CSRF), "header", "X-CSRF-TOKEN"));
    }

    private String validate(Credentials input) {
        String account = input.account() == null ? "" : input.account().strip().toLowerCase(Locale.ROOT);
        if (!account.matches("[a-z0-9_]{3,32}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "账号须为 3–32 位字母、数字或下划线");
        String password = input.password();
        if (password == null || password.isBlank() || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码至少 8 位，最多 72 字节");
        return account;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Profile> register(@RequestBody Credentials input) {
        String account = validate(input);
        String name = input.displayName() == null ? "" : input.displayName().strip();
        if (name.isBlank() || name.length() > 50)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入 1–50 位显示名称");
        try {
            db.update("INSERT INTO user_account(account,display_name,password_hash) VALUES(?,?,?)",
                    account, name, bcrypt.encode(input.password()));
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该账号已被使用");
        }
        return Map.of("data", db.queryForObject("SELECT id, account, display_name FROM user_account WHERE account=?",
                this::profile, account));
    }

    private Profile profile(java.sql.ResultSet rs, int index) throws java.sql.SQLException {
        return new Profile(rs.getLong("id"), rs.getString("account"), rs.getString("display_name"));
    }

    @PostMapping("/login")
    Map<String, Profile> login(@RequestBody Credentials input, HttpServletRequest request) {
        String account = validate(input);
        var row = db.query("SELECT id, account, display_name, password_hash FROM user_account WHERE account=?",
                (rs, i) -> new LoginRow(profile(rs, i), rs.getString("password_hash")), account)
                .stream().findFirst().orElse(null);
        boolean valid = bcrypt.matches(input.password(), row == null ? dummyHash : row.hash());
        if (!valid || row == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号或密码错误");
        // Discard demo identity, previous login and CSRF token together.
        request.getSession().invalidate();
        request.getSession(true).setAttribute(CurrentUser.KEY, row.profile().id());
        return Map.of("data", row.profile());
    }

    @GetMapping("/me")
    Map<String, Profile> me() {
        return Map.of("data", db.query("SELECT id, account, display_name FROM user_account WHERE id=?",
                this::profile, currentUser.currentUserId()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请重新登录")));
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
