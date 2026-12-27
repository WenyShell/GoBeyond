package com.yviang.gobeyond.service;

import com.yviang.gobeyond.entity.Tag;

import java.util.List;

/**
 * 标签服务接口
 */
public interface TagService {

    /**
     * 获取目的地标签
     */
    List<Tag> getDestinationTags();

    /**
     * 获取产品标签
     */
    List<Tag> getTourTags();

    /**
     * 获取所有标签
     */
    List<Tag> getAllTags();
}