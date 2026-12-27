package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.mapper.ItineraryMapper;
import com.yviang.gobeyond.service.ItineraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 行程服务实现类
 */
@Service
@RequiredArgsConstructor
public class ItineraryServiceImpl implements ItineraryService {

    private final ItineraryMapper itineraryMapper;

    @Override
    public List<Itinerary> getByTourId(Long tourId) {
        return itineraryMapper.selectByTourId(tourId);
    }
}