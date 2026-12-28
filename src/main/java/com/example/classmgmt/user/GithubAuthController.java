package com.example.classmgmt.user;

import com.example.classmgmt.user.AccountService.Credentials;
import jakarta.servlet.http.*;
import java.net.URI;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth/github")
public class GithubAuthController {
    private final GithubAuthService github;
    private final SessionService sessions;
    private final ThirdPartyAccountService accounts;
    private final CurrentUser current;

    public GithubAuthController(GithubAuthService github, SessionService sessions,
                                ThirdPartyAccountService accounts, CurrentUser current) {
        this.github = github;
        this.sessions = sessions;
        this.accounts = accounts;
        this.current = current;
    }

    @ModelAttribute
    void protect(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        if ("POST".equals(request.getMethod()))
            sessions.check(request.getSession(false), request.getHeader("X-CSRF-TOKEN"));
    }

    record Ticket(String ticketId) {}

    @PostMapping("/device/start")
    Map<String,?> start(HttpSession session) {
        return Map.of("data", github.start(session));
    }

    @PostMapping("/device/poll")
    Map<String,?> poll(HttpServletRequest request, @RequestBody Ticket ticket) {
        return Map.of("data", github.poll(request, ticket.ticketId()));
    }

    @PostMapping("/device/cancel")
    Map<String,?> cancelDevice(HttpSession session, @RequestBody Ticket ticket) {
        if (ticket.ticketId() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少扫码编号");
        github.cancel(session, ticket.ticketId());
        return Map.of("data", true);
    }

    @PostMapping("/cancel")
    Map<String,?> cancel(HttpSession session) {
        github.cancel(session, null);
        return Map.of("data", true);
    }

    @GetMapping("/authorize")
    ResponseEntity<Void> authorize(HttpSession session) {
        try {
            return ResponseEntity.status(HttpStatus.FOUND).location(github.authorize(session)).build();
        } catch (ResponseStatusException e) {
            return redirect("/user/login.html#unavailable");
        }
    }

    private ResponseEntity<Void> redirect(String path) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(path)).build();
    }

    @GetMapping("/callback")
    ResponseEntity<Void> callback(HttpServletRequest request, @RequestParam(required = false) String state,
            @RequestParam(required = false) String code, @RequestParam(required = false) String error) {
        try {
            return redirect(switch (github.callback(request, state, code, error).status()) {
                case "LOGGED_IN" -> "/#classes";
                case "NEED_BIND" -> "/user/login.html#bind";
                case "DENIED" -> "/user/login.html#denied";
                default -> "/user/login.html#expired";
            });
        } catch (ResponseStatusException | IllegalStateException e) {
            return redirect("/user/login.html#expired");
        } catch (RestClientException | DataAccessException e) {
            return redirect("/user/login.html#unavailable");
        }
    }

    @GetMapping("/pending")
    Map<String,?> pending(HttpServletRequest request) {
        return Map.of("data", Map.of("login", github.pendingLogin(request.getSession(false))));
    }

    @PostMapping("/bind")
    Map<String,?> bind(HttpServletRequest request, @RequestBody Credentials input) {
        return Map.of("data", github.bind(request, input, false));
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,?> register(HttpServletRequest request, @RequestBody Credentials input) {
        return Map.of("data", github.bind(request, input, true));
    }

    @GetMapping("/binding")
    Map<String,?> binding() {
        String login = accounts.githubLogin(current.currentUserId());
        return Map.of("data", Map.of("bound", login != null, "login", login == null ? "" : login));
    }

    @PostMapping("/unbind")
    Map<String,Boolean> unbind() {
        accounts.unlinkGithub(current.currentUserId());
        return Map.of("data", true);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> failure(ResponseStatusException e) {
        var status = HttpStatus.valueOf(e.getStatusCode().value());
        String code = status == HttpStatus.SERVICE_UNAVAILABLE ? "GITHUB_NOT_CONFIGURED" : status.name();
        return ResponseEntity.status(status).body(Map.of("code", code, "message", e.getReason()));
    }

    @ExceptionHandler(RestClientException.class)
    @ResponseStatus(HttpStatus.BAD_GATEWAY)
    Map<String,String> unavailable() {
        return Map.of("code", "GITHUB_UNAVAILABLE", "message", "GitHub 暂时不可用，请稍后重试或使用账号登录。");
    }

    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    Map<String,String> database() {
        return Map.of("code", "DATABASE_UNAVAILABLE", "message", "暂时无法读取绑定信息，请检查数据库与 08 脚本。");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid() {
        return Map.of("code", "INVALID_INPUT", "message", "请检查请求内容。");
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.GONE)
    Map<String,String> expired() {
        return Map.of("code", "EXPIRED", "message", "会话已变化，请重新登录。");
    }
}
