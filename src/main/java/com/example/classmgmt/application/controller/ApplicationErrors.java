package com.example.classmgmt.application.controller;

import com.example.classmgmt.common.ApiException;
import com.example.classmgmt.message.controller.MessageController;
import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import java.util.Objects;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

/**
 * 只处理入班申请与消息接口，避免影响胡明昊班级模块自己的错误格式。
 */
@RestControllerAdvice(assignableTypes = {ApplicationController.class, MessageController.class})
public class ApplicationErrors {
    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, String>> api(ApiException error) {
        return ResponseEntity.status(error.getStatus())
            .body(Map.of("code", error.getCode(), "message", Objects.requireNonNullElse(error.getMessage(), "")));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> status(ResponseStatusException error) {
        HttpStatus status = HttpStatus.valueOf(error.getStatusCode().value());
        return ResponseEntity.status(status).body(Map.of(
            "code", status.name(),
            "message", Objects.requireNonNullElse(error.getReason(), status.getReasonPhrase())));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class,
        ConstraintViolationException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalid() {
        return Map.of("code", "INVALID_INPUT", "message", "请检查邀请码、申请编号、审核结果和拒绝原因。");
    }

    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    Map<String, String> unavailable() {
        return Map.of("code", "DATABASE_UNAVAILABLE", "message", "暂时无法访问申请或推送数据，请检查数据库连接和 04、05 建表脚本。");
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    Map<String, String> internal() {
        return Map.of("code", "INTERNAL_ERROR", "message", "服务内部状态异常，请稍后重试。");
    }
}
