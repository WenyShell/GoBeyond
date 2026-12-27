package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.entity.Banner;
import com.yviang.gobeyond.mapper.BannerMapper;
import com.yviang.gobeyond.service.BannerService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 轮播图服务实现类
 */
@Service
@RequiredArgsConstructor
public class BannerServiceImpl implements BannerService {

    private final BannerMapper bannerMapper;

    @Override
    public List<Banner> getValidBanners() {
        return bannerMapper.selectValidBanners(LocalDateTime.now());
    }
}