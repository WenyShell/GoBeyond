package com.yviang.gobeyond.service;

import com.yviang.gobeyond.entity.Banner;
import java.util.List;

/**
 * 轮播图服务接口
 */
public interface BannerService {

    /**
     * 获取有效的轮播图列表
     */
    List<Banner> getValidBanners();
}