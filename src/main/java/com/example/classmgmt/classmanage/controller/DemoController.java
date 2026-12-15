package com.example.classmgmt.classmanage.controller;

import com.example.classmgmt.classmanage.entity.ClassSummary;
import com.example.classmgmt.classmanage.mapper.ClassMapper;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@Profile("local & !prod & !production")
@RestController
public class DemoController {
    private final ClassMapper mapper;

    public DemoController(ClassMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping("/api/demo/classes")
    public Map<String, List<ClassSummary>> classes() {
        return Map.of("data", mapper.findDemoClasses());
    }

    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> databaseError() {
        return Map.of("code", "DATABASE_UNAVAILABLE", "message", "无法读取测试班级，请检查 MySQL、连接配置和建表脚本。");
    }
}
