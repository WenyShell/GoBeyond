package com.yviang.gobeyond.exception;

/**
 * 权限不足异常（映射 HTTP 403）
 */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
