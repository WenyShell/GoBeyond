package com.yviang.gobeyond.entity;

import lombok.Data;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 出游人实体类
 */
@Data
public class Traveler {

    /** 主键ID */
    private Long id;

    /** 订单ID，关联order表 */
    private Long orderId;

    /** 出行人姓名 */
    private String name;

    /** 类型：1-成人，2-儿童 */
    private Integer type;

    /** 性别：1-男，2-女 */
    private Integer gender;

    /** 生日 */
    private LocalDate birthday;

    /** 身份证号码 */
    private String idCard;

    /** 手机号码 */
    private String phone;

    /** 是否主要联系人：0-否，1-是 */
    private Integer isPrimary;

    /** 创建时间 */
    private LocalDateTime createTime;
}
