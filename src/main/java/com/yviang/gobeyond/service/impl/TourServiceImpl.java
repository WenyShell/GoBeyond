package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.dto.PageResult;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.mapper.TagMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.service.TourService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 旅游产品服务实现类
 */
@Service
@RequiredArgsConstructor
public class TourServiceImpl implements TourService {

    private final TourMapper tourMapper;
    private final TagMapper tagMapper;

    @Override
    public Tour getById(Long id) {
        Tour tour = tourMapper.selectById(id);
        if (tour != null) {
            tourMapper.incrementViewCount(id);
            tour.setItineraries(tourMapper.selectTourItinerary(id));
            tour.setTags(tagMapper.selectByTourId(id));
        }
        return tour;
    }

    @Override
    public List<Tour> getAllActive() {
        List<Tour> tours = tourMapper.selectAllActive();
        attachTags(tours);
        return tours;
    }

    @Override
    public PageResult<Tour> queryTours(TourQueryRequest query) {
        TourQueryRequest effective = (query == null) ? new TourQueryRequest() : query;
        if (effective.getKeyword() != null) {
            String trimmed = effective.getKeyword().trim();
            effective.setKeyword(trimmed.isEmpty() ? null : trimmed);
        }
        long total = tourMapper.countActiveTours(effective);
        List<Tour> list = total > 0 ? tourMapper.queryActiveTours(effective) : Collections.emptyList();
        attachTags(list);
        return PageResult.of(list, total, effective.getSafePage(), effective.getSafeSize());
    }

    @Override
    public List<Tour> getByDestinationId(Long destinationId) {
        List<Tour> tours = tourMapper.selectByDestinationId(destinationId);
        attachTags(tours);
        return tours;
    }

    @Override
    public List<Tour> search(String keyword) {
        List<Tour> tours = tourMapper.search(keyword == null ? "" : keyword.trim());
        attachTags(tours);
        return tours;
    }

    @Override
    public List<Tour> getHotTours(int limit) {
        List<Tour> tours = tourMapper.selectHotTours(limit);
        attachTags(tours);
        return tours;
    }

    @Override
    public List<Tour> getRecommendedTours(int limit) {
        List<Tour> tours = tourMapper.selectRecommendedTours(limit);
        attachTags(tours);
        return tours;
    }

    @Override
    public List<Tour> getFeaturedTours(int limit) {
        List<Tour> tours = tourMapper.selectFeaturedTours(limit);
        attachTags(tours);
        return tours;
    }

    @Override
    public List<Itinerary> getTourItinerary(Long tourId) {
        return tourMapper.selectTourItinerary(tourId);
    }

    private void attachTags(List<Tour> tours) {
        if (tours == null || tours.isEmpty()) {
            return;
        }
        for (Tour tour : tours) {
            if (tour != null && tour.getId() != null) {
                tour.setTags(tagMapper.selectByTourId(tour.getId()));
            }
        }
    }
}
