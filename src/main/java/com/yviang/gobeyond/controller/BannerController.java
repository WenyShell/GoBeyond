package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.entity.Banner;
import com.yviang.gobeyond.service.BannerService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 轮播图控制器
 */
@RestController
@RequestMapping("/api/banners")
@RequiredArgsConstructor
@CrossOrigin
public class BannerController {

    private final BannerService bannerService;

    /**
     * 获取轮播图列表
     */
    @GetMapping
    public Result<List<Banner>> list() {
        return Result.success(bannerService.getValidBanners());
    }
}
