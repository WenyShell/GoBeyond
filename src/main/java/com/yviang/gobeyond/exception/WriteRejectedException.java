package com.yviang.gobeyond.exception;

/**
 * 后端明确确认未写入落库的写入拒绝异常（响应 data.outcome = "rejected"）
 */
public class WriteRejectedException extends RuntimeException {

    public WriteRejectedException(String message) {
        super(message);
    }
}
