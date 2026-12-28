package com.yviang.gobeyond.ai;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * 启动时按当前激活的 Spring profile 初始化 {@link AiEndpointPolicy}。
 *
 * <p>仅当激活 profile 命中专用验收名单（默认 {@code acceptance}、{@code mock-ai}）时，
 * 才放行回环主机与本地 HTTP mock 端点；默认 profile 与其他 profile 下端点校验行为完全不变。</p>
 */
@Component
public class AiEndpointPolicyInitializer {

    /** 覆盖默认专用验收 profile 名单的配置项 */
    public static final String ACCEPTANCE_PROFILES_PROPERTY = "gobeyond.ai.acceptance-profiles";

    public AiEndpointPolicyInitializer(Environment environment) {
        AiEndpointPolicy.configure(Arrays.asList(environment.getActiveProfiles()),
                environment.getProperty(ACCEPTANCE_PROFILES_PROPERTY));
    }
}
