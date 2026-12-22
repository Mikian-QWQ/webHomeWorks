package com.example.classmgmt.user;

import com.example.classmgmt.user.EmailCodes.*;
import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class PasswordController {
    private final AccountService accounts;
    private final SessionService sessions;
    private final CurrentUser current;
    private final EmailCodes codes;
    private final JdbcTemplate db;

    PasswordController(AccountService accounts, SessionService sessions, CurrentUser current,
                       EmailCodes codes, JdbcTemplate db) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.current = current;
        this.codes = codes;
        this.db = db;
    }

    record Input(String email, String code, String currentPassword, String newPassword) {
        String address() {
            String value = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
            if (value.length() > 254 || value.indexOf('@') > 64 || value.contains("..")
                    || !value.matches("[a-z0-9_%+-]+(?:\\.[a-z0-9_%+-]+)*@[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,63}"))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写有效的邮箱地址。");
            return value;
        }
    }

    @ModelAttribute
    void protect(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        if ("POST".equals(request.getMethod()))
            sessions.check(request.getSession(false), request.getHeader("X-CSRF-TOKEN"));
    }

    @GetMapping("/email")
    Map<String,?> email() {
        var email = db.query("SELECT email FROM account_email WHERE user_id=?",
                (rs, i) -> rs.getString(1), current.currentUserId()).stream().findFirst();
        return Map.of("data", Map.of("bound", email.isPresent(), "masked",
                email.map(s -> s.charAt(0) + "***" + s.substring(s.indexOf('@'))).orElse("")));
    }

    private Owner authenticated(Input input) {
        long id = current.currentUserId();
        return new Owner(id, AccountService.version(accounts.checkCurrent(id, input.currentPassword())));
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "该账号或邮箱已绑定，不能重复绑定。");
    }

    @PostMapping("/email/code")
    Map<String,Boolean> sendBinding(@RequestBody Input input, HttpServletRequest request) {
        Owner owner = authenticated(input);
        String email = input.address();
        // Only disclose a duplicate address after its owner has supplied the binding code.
        if (db.queryForObject("SELECT COUNT(*) FROM account_email WHERE user_id=?",
                Integer.class, owner.userId()) != 0) throw conflict();
        codes.send(email, request.getRemoteAddr(), Purpose.BIND, owner);
        return Map.of("data", true);
    }

    @PostMapping("/email/bind")
    Map<String,Boolean> bind(@RequestBody Input input) {
        Owner owner = authenticated(input);
        String email = input.address();
        codes.consume(email, input.code(), Purpose.BIND, owner);
        try {
            db.update("INSERT INTO account_email(user_id,email) VALUES(?,?)", owner.userId(), email);
        } catch (DuplicateKeyException duplicate) {
            throw conflict();
        }
        return Map.of("data", true);
    }

    private String boundAddress(long id) {
        return db.query("SELECT email FROM account_email WHERE user_id=?",
                (rs, i) -> rs.getString(1), id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "当前账号没有绑定邮箱。"));
    }

    @PostMapping("/email/unbind/code")
    Map<String,Boolean> sendUnbind(@RequestBody Input input, HttpServletRequest request) {
        Owner owner = authenticated(input);
        codes.send(boundAddress(owner.userId()), request.getRemoteAddr(), Purpose.UNBIND, owner);
        return Map.of("data", true);
    }

    @Transactional
    @PostMapping("/email/unbind")
    public Map<String,Boolean> unbind(@RequestBody Input input) {
        long id = current.currentUserId();
        String email = db.query("SELECT email FROM account_email WHERE user_id=? FOR UPDATE",
                (rs, i) -> rs.getString(1), id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "当前账号没有绑定邮箱。"));
        codes.consume(email, input.code(), Purpose.UNBIND, authenticated(input));
        db.update("DELETE FROM account_email WHERE user_id=? AND email=?", id, email);
        codes.revokeForAddress(email);
        return Map.of("data", true);
    }

    private Long userFor(String address) {
        return db.query("SELECT user_id FROM account_email WHERE email=?",
                (rs, i) -> rs.getLong(1), address).stream().findFirst().orElse(null);
    }

    @PostMapping("/password/code")
    Map<String,Boolean> sendReset(@RequestBody Input input, HttpServletRequest request) {
        String email = input.address();
        Long id = userFor(email);
        Owner owner = id == null ? null : new Owner(id, AccountService.version(accounts.passwordHash(id)));
        codes.send(email, request.getRemoteAddr(), Purpose.RESET, owner);
        return Map.of("data", true);
    }

    @Transactional
    @PostMapping("/password/reset")
    public Map<String,Boolean> reset(@RequestBody Input input) {
        String email = input.address();
        accounts.validatePassword(input.newPassword());
        // Serialize password recovery with removal of the same binding.
        Long id = db.query("SELECT user_id FROM account_email WHERE email=? FOR UPDATE",
                (rs, i) -> rs.getLong(1), email).stream().findFirst().orElse(null);
        String hash = id == null ? null : accounts.passwordHash(id);
        codes.consume(email, input.code(), Purpose.RESET, id == null ? null : new Owner(id, AccountService.version(hash)));
        accounts.replacePassword(id, hash, input.newPassword());
        return Map.of("data", true);
    }

    @PostMapping("/password/change")
    Map<String,Boolean> change(@RequestBody Input input, HttpSession session) {
        long id = current.currentUserId();
        String hash = accounts.checkCurrent(id, input.currentPassword());
        accounts.replacePassword(id, hash, input.newPassword());
        session.invalidate();
        return Map.of("data", true);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        String code = switch (status) {
            case SERVICE_UNAVAILABLE -> "MAIL_NOT_CONFIGURED";
            case BAD_GATEWAY -> "MAIL_FAILED";
            default -> status.name();
        };
        return ResponseEntity.status(status).body(Map.of("code", code, "message", ex.getReason()));
    }

    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    Map<String,String> database() {
        return Map.of("code", "DATABASE_UNAVAILABLE", "message", "账号服务暂不可用，请检查数据库和 09 脚本。");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid() {
        return Map.of("code", "INVALID_INPUT", "message", "请检查请求内容。");
    }
}
