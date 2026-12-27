package com.yviang.gobeyond.exception;

/**
 * 资源状态冲突异常（映射 HTTP 409）
 */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
