package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.mapper.TagMapper;
import com.yviang.gobeyond.service.TagService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 标签服务实现类
 */
@Service
@RequiredArgsConstructor
public class TagServiceImpl implements TagService {

    private final TagMapper tagMapper;

    @Override
    public List<Tag> getDestinationTags() {
        return tagMapper.selectDestinationTags();
    }

@Override
public List<Tag> getTourTags() {
    return tagMapper.selectTourTags();
}

@Override
public List<Tag> getAllTags() {
    return tagMapper.selectAllTags();
}
}