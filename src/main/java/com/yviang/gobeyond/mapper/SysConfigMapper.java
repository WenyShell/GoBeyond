package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.SysConfig;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * 系统配置Mapper接口
 */
@Mapper
public interface SysConfigMapper {

    /**
     * 根据ID查询配置
     */
    SysConfig selectById(Long id);

    /**
     * 根据配置键查询
     */
    SysConfig selectByConfigKey(String configKey);

    /**
     * 查询所有配置
     */
    List<SysConfig> selectAll();

    /**
     * 插入配置
     */
    int insert(SysConfig sysConfig);

    /**
     * 更新配置
     */
    int update(SysConfig sysConfig);

    /**
     * 根据ID删除配置
     */
    int deleteById(Long id);

    /**
     * 检查配置键是否存在
     */
    int countByConfigKey(String configKey);
}
