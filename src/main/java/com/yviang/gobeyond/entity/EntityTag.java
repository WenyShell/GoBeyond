package com.yviang.gobeyond.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 批量标签关联查询投影对象（用于 {@code selectByTourIds} / {@code selectByDestinationIds} 消除 N+1 查询）。
 */
@Data
public class EntityTag {

    /** 关联主体ID（线路ID或目的地ID） */
    private Long targetId;

    /** 标签ID */
    private Long id;

    /** 标签名称 */
    private String name;

    /** 标签类型：{@code tour} / {@code destination} */
    private String type;

    /** 标签颜色 */
    private String color;

    /** 排序值 */
    private Integer sortOrder;

    /** 创建时间 */
    private LocalDateTime createTime;

    /**
     * 转换为标准 {@link Tag} 实体对象。
     *
     * @return 标准标签对象
     */
    public Tag toTag() {
        Tag tag = new Tag();
        tag.setId(this.id);
        tag.setName(this.name);
        tag.setType(this.type);
        tag.setColor(this.color);
        tag.setSortOrder(this.sortOrder);
        tag.setCreateTime(this.createTime);
        return tag;
    }
}
