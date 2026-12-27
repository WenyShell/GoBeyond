package com.yviang.gobeyond.dto;

import lombok.Data;

/**
 * 登录响应DTO
 */
@Data
public class LoginResponse {
    
    private Long id;
    private String username;
    private String email;
    private String phone;
    private String avatar;
    private String realName;
    private Integer role;
    private String token;
    
    public LoginResponse(Long id, String username, String email, String phone, 
                       String avatar, String realName, Integer role, String token) {
        this.id = id;
        this.username = username;
        this.email = email;
        this.phone = phone;
        this.avatar = avatar;
        this.realName = realName;
        this.role = role;
        this.token = token;
    }
}