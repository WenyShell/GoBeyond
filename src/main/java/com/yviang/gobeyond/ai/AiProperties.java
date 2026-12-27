package com.yviang.gobeyond.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * GoBeyond Spring AI 默认配置属性（读取 application.yml 中的 gobeyond.ai）
 */
@Data
@Component
@ConfigurationProperties(prefix = "gobeyond.ai")
public class AiProperties {

    private String provider = "deepseek";
    private String baseUrl = "https://api.deepseek.com";
    private String apiKey = "";
    private String model = "deepseek-chat";
    private Double temperature = 0.7;
    private Integer maxTokens = 2048;
}
