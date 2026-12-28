package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.EntityTag;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.mapper.DestinationMapper;
import com.yviang.gobeyond.mapper.TagMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.service.DestinationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 目的地领域服务实现类：详情与列表的标签装配统一走批量 IN 查询，消除 N+1。
 */
@Service
@RequiredArgsConstructor
public class DestinationServiceImpl implements DestinationService {

    private final DestinationMapper destinationMapper;
    private final TourMapper tourMapper;
    private final TagMapper tagMapper;

    @Override
    public Destination getById(Long id) {
        Destination destination = destinationMapper.selectById(id);
        if (destination != null) {
            destinationMapper.incrementViewCount(id);
            destination.setTags(destinationMapper.selectDestinationTags(id));
            List<Tour> tours = tourMapper.selectByDestinationId(id);
            attachTourTagsBatch(tours);
            destination.setTours(tours);
        }
        return destination;
    }

    @Override
    public List<Destination> getAllActive() {
        List<Destination> destinations = destinationMapper.selectAllActive();
        attachDestinationTagsBatch(destinations);
        return destinations;
    }

    @Override
    public List<Destination> search(String keyword) {
        return destinationMapper.search(keyword);
    }

    @Override
    public List<Destination> getHotDestinations(int limit) {
        return destinationMapper.selectHotDestinations(limit);
    }

    @Override
    public List<Tag> getDestinationTags(Long destinationId) {
        return destinationMapper.selectDestinationTags(destinationId);
    }

    private void attachTourTagsBatch(List<Tour> tours) {
        if (tours == null || tours.isEmpty()) {
            return;
        }
        List<Long> tourIds = tours.stream()
                .filter(Objects::nonNull)
                .map(Tour::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (tourIds.isEmpty()) {
            return;
        }
        Map<Long, List<Tag>> grouped = groupTags(tagMapper.selectByTourIds(tourIds));
        for (Tour tour : tours) {
            if (tour != null && tour.getId() != null) {
                tour.setTags(grouped.getOrDefault(tour.getId(), Collections.emptyList()));
            }
        }
    }

    private void attachDestinationTagsBatch(List<Destination> destinations) {
        if (destinations == null || destinations.isEmpty()) {
            return;
        }
        List<Long> destIds = destinations.stream()
                .filter(Objects::nonNull)
                .map(Destination::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (destIds.isEmpty()) {
            return;
        }
        Map<Long, List<Tag>> grouped = groupTags(tagMapper.selectByDestinationIds(destIds));
        for (Destination dest : destinations) {
            if (dest != null && dest.getId() != null) {
                dest.setTags(grouped.getOrDefault(dest.getId(), Collections.emptyList()));
            }
        }
    }

    private Map<Long, List<Tag>> groupTags(List<EntityTag> rows) {
        Map<Long, List<Tag>> grouped = new HashMap<>();
        if (rows != null) {
            for (EntityTag row : rows) {
                if (row != null && row.getTargetId() != null) {
                    grouped.computeIfAbsent(row.getTargetId(), k -> new ArrayList<>()).add(row.toTag());
                }
            }
        }
        return grouped;
    }
}
