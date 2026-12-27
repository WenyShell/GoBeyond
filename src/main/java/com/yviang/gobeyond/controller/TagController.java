package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.service.TagService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 标签控制器
 */
@RestController
@RequestMapping("/api/tags")
@RequiredArgsConstructor
@CrossOrigin
public class TagController {

    private final TagService tagService;

    /**
     * 获取所有目的地标签
     */
    @GetMapping("/destinations")
    public Result<List<Tag>> destinationTags() {
        return Result.success(tagService.getDestinationTags());
    }

/**
 * 获取所有产品标签
 */
@GetMapping("/tours")
public Result<List<Tag>> tourTags() {
    return Result.success(tagService.getTourTags());
}

/**
 * 获取所有标签
 */
@GetMapping
public Result<List<Tag>> allTags() {
    return Result.success(tagService.getAllTags());
}
}
