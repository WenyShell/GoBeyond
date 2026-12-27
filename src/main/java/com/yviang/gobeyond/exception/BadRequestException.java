package com.yviang.gobeyond.exception;

/**
 * 客户端请求校验失败（HTTP 400 / 业务码 400）
 */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
