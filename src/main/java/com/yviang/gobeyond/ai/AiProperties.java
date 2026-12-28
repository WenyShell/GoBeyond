package com.yviang.gobeyond.ai;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * GoBeyond Spring AI 默认配置属性，绑定 {@code application.yml} 中的 {@code gobeyond.ai.*} 前缀。
 *
 * <p>当数据库 {@code ai_model_config} 表无覆盖记录或读取异常时，由 {@link AiConfigService} 自动回退使用本配置。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "gobeyond.ai")
public class AiProperties {

    static final String DEEPSEEK_DEFAULT_MODEL = "deepseek-flash";

    /** 默认模型服务商标识 */
    private String provider = "deepseek";

    /** 默认 OpenAI 兼容协议 Base URL */
    private String baseUrl = "https://api.deepseek.com";
    @ToString.Exclude
    /** 默认 API Key（留空时系统自动以本地数据引擎模式运行，实现零外部依赖秒级启动） */
    private String apiKey = "";

    /** 默认对话模型名称 */
    private String model = DEEPSEEK_DEFAULT_MODEL;

    /** 默认采样温度（控制回复多样性） */
    private Double temperature = 0.7;

    /** 默认单次回复最大 Token 数 */
    private Integer maxTokens = 2048;
}
