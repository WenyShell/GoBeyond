package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.AiModelConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * Spring AI 动态模型配置 Mapper
 */
@Mapper
public interface AiModelConfigMapper {

    AiModelConfig selectByConfigKey(@Param("configKey") String configKey);

    int upsert(AiModelConfig config);

    int deleteByConfigKey(@Param("configKey") String configKey);
}
