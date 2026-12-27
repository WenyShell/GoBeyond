package com.yviang.gobeyond.exception;

/**
 * 未登录或认证无效异常（HTTP 401 / 业务码 401）
 */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
