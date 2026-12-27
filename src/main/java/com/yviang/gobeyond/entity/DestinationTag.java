package com.yviang.gobeyond.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 目的地标签关联实体类
 */
@Data
public class DestinationTag {

    /** 主键ID */
    private Long id;

    /** 目的地ID，关联destination表 */
    private Long destinationId;

    /** 标签ID，关联tag表 */
    private Long tagId;

    /** 创建时间 */
    private LocalDateTime createTime;
}
