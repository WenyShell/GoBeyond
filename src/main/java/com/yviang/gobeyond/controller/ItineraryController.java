package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.service.ItineraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 行程控制器
 */
@RestController
@RequestMapping("/api/itineraries")
@RequiredArgsConstructor
@CrossOrigin
public class ItineraryController {

    private final ItineraryService itineraryService;

    /**
     * 获取产品的行程
     */
    @GetMapping("/tour/{tourId}")
    public Result<List<Itinerary>> getByTourId(@PathVariable Long tourId) {
        return Result.success(itineraryService.getByTourId(tourId));
    }
}
