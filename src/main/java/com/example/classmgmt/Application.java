package com.example.classmgmt;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

//这里是项目启动文件喵QWQ
@SpringBootApplication
public class Application {
    public static void main(String[] args) {
        // Only normal launches load local credentials. Tests and the E2E fixture start their own contexts.
        new SpringApplicationBuilder(Application.class)
                .properties("spring.config.import=optional:file:./.env[.properties]")
                .run(args);
    }
}
