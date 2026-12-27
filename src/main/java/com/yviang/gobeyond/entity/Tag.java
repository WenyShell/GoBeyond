package com.yviang.gobeyond.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 标签实体类
 */
@Data
public class Tag {

    /** 主键ID */
    private Long id;

    /** 标签名称 */
    private String name;

    /** 标签类型：destination-目的地标签，tour-产品标签 */
    private String type;

    /** 标签颜色 */
    private String color;

    /** 排序值 */
    private Integer sortOrder;

    /** 创建时间 */
    private LocalDateTime createTime;
}
