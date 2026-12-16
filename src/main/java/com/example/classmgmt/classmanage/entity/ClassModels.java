package com.example.classmgmt.classmanage.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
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

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Classroom(Long id, String name, String description, String role, String inviteCode) {}
    public record Member(Long userId, String displayName, String studentNo, String role) {}
    public record Preview(Long id, String name) {}
    public record Identity(Long id, String displayName) {}
}
