package com.yviang.gobeyond.common;

import lombok.Data;

import java.awt.image.BufferedImage;

/**
 * 验证码DTO
 */
@Data
public class CaptchaCode {
    
    private BufferedImage image;
    
    private String code;
    
    private String uuid;
    
    public CaptchaCode(BufferedImage image, String code, String uuid) {
        this.image = image;
        this.code = code;
        this.uuid = uuid;
    }
}