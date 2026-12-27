package com.yviang.gobeyond.service;

import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Tag;
import java.util.List;

/**
 * 目的地服务接口
 */
public interface DestinationService {
    
    /**
     * 根据ID查询目的地
     */
    Destination getById(Long id);
    
    /**
     * 获取所有上架的目的地
     */
    List<Destination> getAllActive();
    
    /**
     * 搜索目的地
     */
    List<Destination> search(String keyword);
    
/**
 * 获取热门目的地
 */
List<Destination> getHotDestinations(int limit);

/**
 * 获取目的地的标签
 */
List<Tag> getDestinationTags(Long destinationId);
}
