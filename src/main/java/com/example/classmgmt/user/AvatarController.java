package com.example.classmgmt.user;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
public class AvatarController {
    private final AvatarService avatars;
    private final CurrentUser currentUser;

    public AvatarController(AvatarService avatars, CurrentUser currentUser) {
        this.avatars = avatars;
        this.currentUser = currentUser;
    }

    @GetMapping(value = "/api/avatars/{name}", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> image(@PathVariable String name) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .header("X-Content-Type-Options", "nosniff")
            .body(avatars.read(currentUser.currentUserId(), name));
    }
}
