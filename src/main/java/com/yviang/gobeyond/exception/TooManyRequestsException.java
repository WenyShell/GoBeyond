package com.yviang.gobeyond.exception;

/**
 * 频控/冷却限流异常（映射 HTTP 429 / 业务码 429）。
 */
public class TooManyRequestsException extends RuntimeException {

    public TooManyRequestsException(String message) {
        super(message);
    }
}
