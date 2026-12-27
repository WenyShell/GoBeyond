package com.yviang.gobeyond.service;

import com.yviang.gobeyond.entity.Itinerary;
import java.util.List;

/**
 * 行程服务接口
 */
public interface ItineraryService {

    /**
     * 根据产品ID获取行程
     */
    List<Itinerary> getByTourId(Long tourId);
}