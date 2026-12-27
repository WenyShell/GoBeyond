package com.yviang.gobeyond.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 产品标签关联实体类
 */
@Data
public class TourTag {

    /** 主键ID */
    private Long id;

    /** 产品ID，关联tour表 */
    private Long tourId;

    /** 标签ID，关联tag表 */
    private Long tagId;

    /** 创建时间 */
    private LocalDateTime createTime;
}
