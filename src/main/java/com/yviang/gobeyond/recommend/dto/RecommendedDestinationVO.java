package com.yviang.gobeyond.recommend.dto;

import com.yviang.gobeyond.entity.Destination;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * 相似目的地推荐视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecommendedDestinationVO {

    /** 推荐的目的地实体（含标签） */
    private Destination destination;

    /** 内容特征综合相似度得分 [0, 1] */
    private double matchScore;

    /** 主推荐理由编码 */
    private String reasonCode;

    /** 单句自然编辑部推荐理由（不超过 18 字） */
    private String reasonText;

    /** 推荐理由视觉语义色：季节类为 {@code accent}，其余为 {@code brand} */
    private String reasonTone;

    /** 命中标签列表（最多 2 个） */
    @Builder.Default
    private List<String> matchTags = Collections.emptyList();
}
