package com.example.classmgmt;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:avatars;MODE=MySQL",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.sql.init.mode=always", "classes.super-admin-id=1",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql,"
        + "file:database/07_user_auth.sql,file:database/04_application.sql,file:database/05_push.sql,"
        + "file:database/08_third_party_auth.sql,file:database/09_account_email.sql,file:database/10_class_creator.sql"
})
@AutoConfigureMockMvc
class AvatarTests {
    @TempDir static Path folder;
    @DynamicPropertySource
    static void config(DynamicPropertyRegistry properties) {
        properties.add("avatars.directory", () -> folder.toString());
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired TransactionTemplate transactions;
    private static final String ENDPOINT = "/api/auth/avatar";
    private final MockHttpSession owner = login(2);

    private MockHttpSession login(long id) {
        var session = new MockHttpSession();
        session.setAttribute("userId", id);
        return session;
    }

    @BeforeEach
    void seed() {
        db.update("DELETE FROM class_member");
        db.update("DELETE FROM class_info");
        db.update("DELETE FROM user_account");
        db.update("INSERT INTO user_account(id,display_name,account,password_hash) VALUES "
            + "(1,'教师','teacher','hash'),(2,'同学','student','hash'),(3,'访客','other','hash')");
        db.update("INSERT INTO class_info(id,name,invite_code,creator_id) VALUES(5,'甲班','ABC',1)");
        db.update("INSERT INTO class_member VALUES(5,1,'ADMIN'),(5,2,'MEMBER')");
    }

    private String token(MockHttpSession session) throws Exception {
        mvc.perform(get("/api/auth/csrf").session(session)).andExpect(status().isOk());
        return (String) session.getAttribute("class.csrf");
    }

    private byte[] picture(String format) throws IOException {
        var img = new BufferedImage(120, 40, BufferedImage.TYPE_INT_RGB);
        for (int x = 40; x < 80; x++)
            for (int y = 0; y < 40; y++) img.setRGB(x, y, 0xff3344);
        var out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    private ResultActions upload(byte[] bytes) throws Exception {
        return mvc.perform(multipart(ENDPOINT).file("file", bytes).session(owner)
            .header("X-CSRF-TOKEN", token(owner)));
    }

    private String save(String format) throws Exception {
        upload(picture(format)).andExpect(status().isOk()).andExpect(jsonPath("$.data.avatarUrl").isNotEmpty());
        String url = db.queryForObject("SELECT avatar_url FROM user_account WHERE id=2", String.class);
        assertTrue(url.matches("/api/avatars/[a-f0-9-]{36}[.]png"));
        return url;
    }

    @Test
    void squareAvatarPersistsInProfileAndRosterAndIsPrivateToClassmates() throws Exception {
        String url = save("png");
        mvc.perform(get("/api/auth/me").session(owner)).andExpect(jsonPath("$.data.avatarUrl").value(url));
        mvc.perform(get("/api/classes/context").session(owner)).andExpect(jsonPath("$.data.user.avatarUrl").value(url));
        mvc.perform(get("/api/classes/5/members").session(login(1))).andExpect(jsonPath("$.data[1].avatarUrl").value(url));
        var bytes = mvc.perform(get(url).session(login(1))).andExpect(status().isOk())
                .andExpect(content().contentType("image/png")).andReturn().getResponse().getContentAsByteArray();
        var img = ImageIO.read(new ByteArrayInputStream(bytes));
        assertEquals(256, img.getWidth());
        assertEquals(256, img.getHeight());
        assertEquals(0xff3344, img.getRGB(20, 128) & 0xffffff);
        mvc.perform(get(url).session(login(3))).andExpect(status().isNotFound());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        db.update("DELETE FROM class_member WHERE user_id=1");
        mvc.perform(get(url).session(login(1))).andExpect(status().isNotFound());
    }

    @Test
    void rejectsBadFilesAndMissingCredentialsWithoutOverwritingAvatar() throws Exception {
        byte[] bytes = picture("png");
        mvc.perform(multipart(ENDPOINT).file("file", bytes).session(owner)).andExpect(status().isForbidden());
        var guest = new MockHttpSession();
        mvc.perform(multipart(ENDPOINT).file("file", bytes).session(guest)
                .header("X-CSRF-TOKEN", token(guest))).andExpect(status().isUnauthorized());
        String url = save("jpeg");
        upload(new byte[0]).andExpect(status().isBadRequest());
        upload("<svg/>".getBytes()).andExpect(status().isBadRequest());
        upload(picture("gif")).andExpect(status().isBadRequest());
        upload(new byte[2097153]).andExpect(status().isPayloadTooLarge());
        mvc.perform(get(url).session(owner)).andExpect(status().isOk());
    }

    @Test
    void replacementAndAccountDeletionRemoveFilesOnlyAfterCommit() throws Exception {
        String first = save("jpeg");
        String next = save("png");
        assertNotEquals(first, next);
        assertFalse(Files.exists(folder.resolve(Path.of(first).getFileName())));
        Path file = folder.resolve(Path.of(next).getFileName());
        assertTrue(Files.exists(file));
        String discarded = transactions.execute(status -> {
            try {
                String rolledBack = save("png");
                assertTrue(Files.exists(file));
                assertNotEquals(next, rolledBack);
                status.setRollbackOnly();
                return rolledBack;
            } catch (Exception ex) { throw new AssertionError(ex); }
        });
        assertFalse(Files.exists(folder.resolve(Path.of(discarded).getFileName())));
        mvc.perform(get(next).session(owner)).andExpect(status().isOk());
        var admin = login(1);
        mvc.perform(delete("/api/admin/users/2").session(admin).header("X-CSRF-TOKEN", token(admin))
            .contentType("application/json").content("{\"account\":\"student\"}")).andExpect(status().isOk());
        assertFalse(Files.exists(file));
    }
}
