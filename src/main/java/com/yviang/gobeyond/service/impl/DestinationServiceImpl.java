package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.mapper.DestinationMapper;
import com.yviang.gobeyond.mapper.TagMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.service.DestinationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 目的地领域服务实现类。
 *
 * <p>提供公开只读的目的地列表、关键词检索、热门目的地与详情查询能力；
 * 详情页同步累加浏览计数并级联装配关联标签及旗下在售旅游线路。</p>
 */
@Service
@RequiredArgsConstructor
public class DestinationServiceImpl implements DestinationService {

    private final DestinationMapper destinationMapper;
    private final TourMapper tourMapper;
    private final TagMapper tagMapper;

    /**
     * 查询单个目的地详情，自动递增浏览量并装配目的地标签及其关联在售线路与线路标签。
     *
     * @param id 目的地ID
     * @return 目的地完整实体，不存在或已删除时返回 {@code null}
     */
    @Override
    public Destination getById(Long id) {
        Destination destination = destinationMapper.selectById(id);
        if (destination != null) {
            destinationMapper.incrementViewCount(id);
            destination.setTags(destinationMapper.selectDestinationTags(id));
            List<Tour> tours = tourMapper.selectByDestinationId(id);
            if (tours != null) {
                for (Tour tour : tours) {
                    if (tour != null && tour.getId() != null) {
                        tour.setTags(tagMapper.selectByTourId(tour.getId()));
                    }
                }
            }
            destination.setTours(tours);
        }
        return destination;
    }

    /**
     * 查询全部上架目的地并逐一装配目的地标签。
     *
     * @return 上架目的地列表（按排序序号升序）
     */
    @Override
    public List<Destination> getAllActive() {
        List<Destination> destinations = destinationMapper.selectAllActive();
        if (destinations != null) {
            for (Destination dest : destinations) {
                if (dest != null && dest.getId() != null) {
                    dest.setTags(destinationMapper.selectDestinationTags(dest.getId()));
                }
            }
        }
        return destinations;
    }

    /**
     * 按关键词模糊匹配目的地名称、简介或地理位置。
     *
     * @param keyword 检索关键词
     * @return 匹配的目的地列表
     */
    @Override
    public List<Destination> search(String keyword) {
        return destinationMapper.search(keyword);
    }

    /**
     * 按浏览热度降序获取热门目的地。
     *
     * @param limit 返回条数上限
     * @return 热门目的地列表
     */
    @Override
    public List<Destination> getHotDestinations(int limit) {
        return destinationMapper.selectHotDestinations(limit);
    }

    /**
     * 获取指定目的地关联的标签列表。
     *
     * @param destinationId 目的地ID
     * @return 标签列表
     */
    @Override
    public List<Tag> getDestinationTags(Long destinationId) {
        return destinationMapper.selectDestinationTags(destinationId);
    }
}
