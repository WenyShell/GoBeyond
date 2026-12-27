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
 * 目的地服务实现类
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
}
