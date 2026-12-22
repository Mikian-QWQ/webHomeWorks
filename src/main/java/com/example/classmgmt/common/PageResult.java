package com.example.classmgmt.common;

import java.util.List;

/**
 * 统一的分页响应：{"items":[...],"total":12,"page":1,"size":20}。
 */
public record PageResult<T>(List<T> items, long total, int page, int size) {
}
