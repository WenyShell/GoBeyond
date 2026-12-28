package com.yviang.gobeyond.favorite.dto;

import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Tour;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * 用户收藏全量视图响应对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FavoriteListResponse {

    /** 收藏的在售旅游线路列表（含标签） */
    @Builder.Default
    private List<Tour> tours = Collections.emptyList();

    /** 收藏的上架目的地列表（含标签） */
    @Builder.Default
    private List<Destination> destinations = Collections.emptyList();

    /** 收藏线路ID有序列表 */
    @Builder.Default
    private List<Long> tourIds = Collections.emptyList();

    /** 收藏目的地ID有序列表 */
    @Builder.Default
    private List<Long> destinationIds = Collections.emptyList();
}
