package com.yviang.gobeyond.entity;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 目的地实体类
 */
@Data
public class Destination {

    /** 主键ID */
    private Long id;

    /** 目的地名称 */
    private String name;

    /** 目的地描述 */
    private String description;

    /** 详细位置 */
    private String location;

    /** 省份 */
    private String province;

    /** 城市 */
    private String city;

    /** 参考价格 */
    private BigDecimal price;

    /** 目的地主图URL */
    private String image;

    /** 图片列表，JSON格式 */
    private String images;

    /** 评分 */
    private BigDecimal rating;

    /** 最佳旅游时间 */
    private String bestTime;

    /** 推荐游玩时长 */
    private String duration;

    /** 亮点介绍，JSON格式 */
    private String highlights;

    /** 交通信息 */
    private String trafficInfo;

    /** 温馨提示 */
    private String tips;

    /** 排序值 */
    private Integer sortOrder;

    /** 状态：0-下架，1-上架 */
    private Integer status;

    /** 浏览次数 */
    private Integer viewCount;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 是否删除：0-否，1-是 */
    private Integer isDeleted;

    /** 关联标签列表（非数据库字段，详情装配） */
    private List<Tag> tags;

    /** 关联在售旅游线路列表（非数据库字段，详情装配） */
    private List<Tour> tours;
}
