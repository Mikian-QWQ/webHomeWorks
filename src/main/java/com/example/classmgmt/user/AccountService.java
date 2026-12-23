package com.example.classmgmt.user;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final String dummyHash = bcrypt.encode(UUID.randomUUID().toString());
    private final JdbcTemplate db;

    public AccountService(JdbcTemplate db) {
        this.db = db;
    }

    record Credentials(String account, String password, String displayName) {}
    record Profile(long id, String account, String displayName, String avatarUrl, @JsonIgnore String passwordVersion) {}
    private record LoginRow(Profile profile, String hash) {}

    private String validate(Credentials input) {
        String account = input.account() == null ? "" : input.account().strip().toLowerCase(Locale.ROOT);
        if (!account.matches("[a-z0-9_]{3,32}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "账号须为 3–32 位字母、数字或下划线");
        validatePassword(input.password());
        return account;
    }

    void validatePassword(String password) {
        if (password == null || password.isBlank() || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码至少 8 位，最多 72 字节");
    }

    static String version(String hash) {
        if (hash == null) return "";
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(hash.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    String passwordHash(long id) {
        // A deleted account has no current password version. Its old sessions must expire.
        return db.query("SELECT password_hash FROM user_account WHERE id=?",
                rs -> rs.next() ? rs.getString(1) : null, id);
    }

    String checkCurrent(long id, String password) {
        validatePassword(password);
        String hash = passwordHash(id);
        if (hash == null || !bcrypt.matches(password, hash))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "当前密码不正确。");
        return hash;
    }

    void replacePassword(long id, String hash, String password) {
        validatePassword(password);
        if (bcrypt.matches(password, hash))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "新密码不能与当前密码相同。");
        if (db.update("UPDATE user_account SET password_hash=? WHERE id=? AND password_hash=?",
                bcrypt.encode(password), id, hash) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "密码已更改，请重新登录。");
    }

    @Transactional
    public Profile register(Credentials input) {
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
        return db.queryForObject("SELECT id, account, display_name, avatar_url, password_hash FROM user_account WHERE account=?",
                this::profile, account);
    }

    private Profile profile(java.sql.ResultSet rs, int index) throws java.sql.SQLException {
        return new Profile(rs.getLong("id"), rs.getString("account"), rs.getString("display_name"),
                rs.getString("avatar_url"), version(rs.getString("password_hash")));
    }

    public Profile authenticate(Credentials input) {
        String account = validate(input);
        var row = db.query("SELECT id, account, display_name, avatar_url, password_hash FROM user_account WHERE account=?",
                (rs, i) -> new LoginRow(profile(rs, i), rs.getString("password_hash")), account)
                .stream().findFirst().orElse(null);
        boolean valid = bcrypt.matches(input.password(), row == null || row.hash() == null ? dummyHash : row.hash());
        if (!valid || row == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号或密码错误");
        return row.profile();
    }

    public Profile find(long id) {
        return db.query("SELECT id, account, display_name, avatar_url, password_hash FROM user_account WHERE id=?",
                this::profile, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请重新登录"));
    }
}
