package com.example.classmgmt.classmanage.controller;

import com.example.classmgmt.classmanage.service.ClassSession;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@ConditionalOnProperty(name = "classes.demo-identities", havingValue = "true")
@Profile("local & !prod & !production")
@RestController
public class SampleController {
    private final ClassSession session;

    public SampleController(ClassSession session) {
        this.session = session;
    }

    @PostMapping("/api/demo/identity/{id}")
    public Map<String, Boolean> select(@PathVariable long id,
            @RequestHeader(value = "X-CSRF-TOKEN", required = false) String token) {
        session.checkToken(token);
        session.selectSample(id);
        return Map.of("data", true);
    }
}
