package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.service.DestinationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 目的地控制器
 */
@RestController
@RequestMapping("/api/destinations")
@RequiredArgsConstructor
@CrossOrigin
public class DestinationController {

    private final DestinationService destinationService;

    /**
     * 获取目的地列表
     */
    @GetMapping
    public Result<List<Destination>> list() {
        return Result.success(destinationService.getAllActive());
    }

    /**
     * 获取目的地详情（含关联标签与在售线路）
     */
    @GetMapping("/{id}")
    public Result<Destination> detail(@PathVariable Long id) {
        Destination destination = destinationService.getById(id);
        if (destination == null) {
            throw new com.yviang.gobeyond.exception.NotFoundException("目的地不存在");
        }
        return Result.success(destination);
    }

    /**
     * 搜索目的地
     */
    @GetMapping("/search")
    public Result<List<Destination>> search(@RequestParam String keyword) {
        return Result.success(destinationService.search(keyword));
    }

/**
 * 获取热门目的地
 */
@GetMapping("/hot")
public Result<List<Destination>> hot(@RequestParam(defaultValue = "6") int limit) {
    return Result.success(destinationService.getHotDestinations(limit));
}

/**
 * 获取目的地的标签
 */
@GetMapping("/{id}/tags")
public Result<List<Tag>> getDestinationTags(@PathVariable Long id) {
    return Result.success(destinationService.getDestinationTags(id));
}
}
