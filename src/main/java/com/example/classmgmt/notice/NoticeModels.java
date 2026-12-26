package com.example.classmgmt.notice;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;

public final class NoticeModels {
    private NoticeModels() {}

    public record Publish(@NotNull @Positive Long classId, @NotBlank @Size(max=50) String title,
                          @NotBlank @Size(max=2000) String body) {}
    public record Edit(@NotBlank @Size(max=50) String title, @NotBlank @Size(max=2000) String body) {}
    public record Comment(@NotBlank @Size(max=300) String body) {}
    public record Item(Long id, String title, String author, LocalDateTime time,
                       boolean unread, long replyCount) {}
    public record Page(List<Item> items, long total, long unreadCount, int page, int size) {}
    public record Detail(Long id, Long classId, String title, String body, String author, LocalDateTime time) {}
    public record Reply(Long id, String body, String author, LocalDateTime time) {}

    // JDBC writes the generated primary key into this object after an insert.
    public static final class Key {
        public Long id;
    }
}
