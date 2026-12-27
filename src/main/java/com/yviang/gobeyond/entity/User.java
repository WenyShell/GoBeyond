package com.yviang.gobeyond.entity;

import lombok.Data;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 用户实体类
 */
@Data
public class User {

    /** 主键ID */
    private Long id;

    /** 用户名，用于登录 */
    private String username;

    /** 密码（加密存储） */
    private String password;

    /** 邮箱地址 */
    private String email;

    /** 手机号码 */
    private String phone;

    /** 头像URL */
    private String avatar;

    /** 真实姓名 */
    private String realName;

    /** 身份证号码 */
    private String idCard;

    /** 性别：0-未知，1-男，2-女 */
    private Integer gender;

    /** 生日 */
    private LocalDate birthday;

    /** 用户状态：0-禁用，1-启用 */
    private Integer status;

    /** 用户角色：0-普通用户，1-管理员 */
    private Integer role;

    /** 用户偏好设置，JSON格式 */
    private String preferences;

    /** 最后登录时间 */
    private LocalDateTime lastLoginTime;

    /** 最后登录IP */
    private String lastLoginIp;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 是否删除：0-否，1-是 */
    private Integer isDeleted;

    /** JWT token（不存数据库，仅用于返回） */
    private String token;
}
