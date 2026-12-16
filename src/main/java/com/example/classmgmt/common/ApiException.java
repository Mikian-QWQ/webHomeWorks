package com.example.classmgmt.common;

import org.springframework.http.HttpStatus;

/**
 * 业务错误。模块自己的异常处理器把它转换成统一的 code/message 响应。
 */
public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
