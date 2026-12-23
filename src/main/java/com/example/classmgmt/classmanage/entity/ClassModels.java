package com.example.classmgmt.classmanage.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class ClassModels {
    private ClassModels() {}

    public record Settings(@NotBlank @Size(max = 80) String name,
                           @Size(max = 255) String description) {
        public Settings {
            name = name == null ? "" : name.strip();
            description = description == null ? "" : description.strip();
        }
    }

    public record SettingsPatch(@Size(min = 1, max = 80) String name,
                                @Size(max = 255) String description) {
        public SettingsPatch {
            if (name != null) name = name.strip();
            if (description != null) description = description.strip();
        }

        @AssertTrue
        public boolean isUpdateProvided() {
            return name != null || description != null;
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Classroom(Long id, String name, String description, String role, String inviteCode) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Member(Long userId, String displayName, String role, String avatarUrl) {}
    public record Preview(Long id, String name) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Identity(Long id, String displayName, String avatarUrl) {}
    public record UserPermission(long id, String account, String displayName, boolean canCreate) {}
}
