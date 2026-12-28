package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.dto.PageResult;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.exception.NotFoundException;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.service.TourService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 旅游产品控制器
 */
@RestController
@RequestMapping("/api/tours")
@RequiredArgsConstructor
@CrossOrigin
public class TourController {

    private final TourService tourService;

    /**
     * 获取产品列表（支持关键词、目的地、标签、价格区间、天数区间、个性化匹配排序 {@code sort=match} 与分页）
     */
    @GetMapping
    public Result<PageResult<Tour>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long destinationId,
            @RequestParam(required = false) Long tagId,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Integer minDays,
            @RequestParam(required = false) Integer maxDays,
            @RequestParam(required = false, defaultValue = "default") String sort,
            @RequestParam(required = false, defaultValue = "1") Integer page,
            @RequestParam(required = false, defaultValue = "12") Integer size,
            @RequestParam(required = false) String tags,
            @RequestParam(required = false) String budgetLevel,
            @RequestParam(required = false) String daysRange,
            @RequestParam(required = false) String travelStyles,
            @RequestHeader(value = "X-Visitor-Id", required = false) String visitorId
    ) {
        TourQueryRequest query = new TourQueryRequest();
        String effectiveKeyword = (q != null && !q.trim().isEmpty()) ? q : keyword;
        query.setKeyword(effectiveKeyword);
        query.setDestinationId(destinationId);
        query.setTagId(tagId);
        query.setMinPrice(minPrice);
        query.setMaxPrice(maxPrice);
        query.setMinDays(minDays);
        query.setMaxDays(maxDays);
        query.setSort(sort);
        query.setPage(page);
        query.setSize(size);
        query.setTags(parseCsv(tags));
        query.setBudgetLevel(budgetLevel);
        query.setDaysRange(daysRange);
        query.setTravelStyles(parseCsv(travelStyles));
        query.setUserId(UserContext.getCurrentUserId());
        query.setVisitorId(visitorId);
        return Result.success(tourService.queryTours(query));
    }

    /**
     * 获取产品详情（含关联行程与标签）
     */
    @GetMapping("/{id}")
    public Result<Tour> detail(@PathVariable Long id) {
        Tour tour = tourService.getById(id);
        if (tour == null) {
            throw new NotFoundException("产品不存在");
        }
        return Result.success(tour);
    }

    /**
     * 根据目的地获取产品
     */
    @GetMapping("/destination/{destinationId}")
    public Result<List<Tour>> getByDestination(@PathVariable Long destinationId) {
        return Result.success(tourService.getByDestinationId(destinationId));
    }

    /**
     * 搜索产品
     */
    @GetMapping("/search")
    public Result<List<Tour>> search(@RequestParam String keyword) {
        return Result.success(tourService.search(keyword));
    }

    /**
     * 获取热门产品
     */
    @GetMapping("/hot")
    public Result<List<Tour>> hot(@RequestParam(defaultValue = "4") int limit) {
        return Result.success(tourService.getHotTours(limit));
    }

    /**
     * 获取推荐产品（接入混合推荐引擎，按登录态或 {@code X-Visitor-Id} 个性化排序并附带推荐理由）
     */
    @GetMapping("/recommended")
    public Result<List<Tour>> recommended(
            @RequestParam(defaultValue = "4") int limit,
            @RequestHeader(value = "X-Visitor-Id", required = false) String visitorId
    ) {
        return Result.success(tourService.getRecommendedTours(limit, UserContext.getCurrentUserId(), visitorId));
    }

    /**
     * 获取精选产品
     */
    @GetMapping("/featured")
    public Result<List<Tour>> featured(@RequestParam(defaultValue = "4") int limit) {
        return Result.success(tourService.getFeaturedTours(limit));
    }

    /**
     * 获取旅游产品行程（兼容 /itinerary 与 /itineraries）
     */
    @GetMapping({"/{id}/itinerary", "/{id}/itineraries"})
    public Result<List<Itinerary>> getTourItinerary(@PathVariable Long id) {
        return Result.success(tourService.getTourItinerary(id));
    }

    private List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return Collections.emptyList();
        }
        List<String> items = new ArrayList<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                items.add(trimmed);
            }
        }
        return items;
    }
}
