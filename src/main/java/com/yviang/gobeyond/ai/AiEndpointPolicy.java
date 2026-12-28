package com.yviang.gobeyond.ai;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * AI 端点校验的 profile 判定开关。
 *
 * <p>默认 profile 与其他任何 profile 下 {@link #allowsLocalMockEndpoints()} 恒为 {@code false}，
 * 端点校验保持原有严格策略：仅允许公网 HTTPS，拒绝回环、私有网段、169.254 与云元数据地址。</p>
 *
 * <p>仅当激活的 Spring profile 命中专用验收 profile 名单时，才额外放行回环主机（{@code localhost}、
 * {@code *.localhost}、{@code 127.0.0.0/8}、{@code ::1}）以及指向回环主机的本地 HTTP mock 端点。
 * 该开关只作用于端点校验，不影响鉴权、会话归属、密钥与地址绑定等任何其他逻辑。</p>
 *
 * <p>启用方式：以 {@code --spring.profiles.active=acceptance}（或 {@code mock-ai}）启动，
 * 名单可用配置项 {@code gobeyond.ai.acceptance-profiles} 覆盖。</p>
 */
final class AiEndpointPolicy {

    /** 默认专用验收 profile 名单（逗号分隔，可用 {@code gobeyond.ai.acceptance-profiles} 覆盖） */
    static final String DEFAULT_ACCEPTANCE_PROFILES = "acceptance,mock-ai";

    private static volatile boolean localMockEndpointsAllowed;

    private AiEndpointPolicy() {
    }

    /**
     * 按当前激活的 Spring profile 与配置的验收 profile 名单重新判定是否放行本地 mock 端点。
     *
     * @param activeProfiles      当前激活的 profile 名称
     * @param acceptanceProfiles  逗号分隔的专用验收 profile 名单；为空时回退默认名单
     */
    static void configure(Collection<String> activeProfiles, String acceptanceProfiles) {
        Set<String> allowed = parseProfiles(acceptanceProfiles == null || acceptanceProfiles.isBlank()
                ? DEFAULT_ACCEPTANCE_PROFILES : acceptanceProfiles);
        boolean active = activeProfiles != null && activeProfiles.stream()
                .filter(java.util.Objects::nonNull)
                .map(name -> name.trim().toLowerCase(Locale.ROOT))
                .anyMatch(allowed::contains);
        localMockEndpointsAllowed = active;
    }

    /** 恢复默认严格判定（未激活任何验收 profile 时的初始状态）。 */
    static void reset() {
        localMockEndpointsAllowed = false;
    }

    /** 当前 profile 是否允许回环主机与本地 HTTP mock 端点。 */
    static boolean allowsLocalMockEndpoints() {
        return localMockEndpointsAllowed;
    }

    private static Set<String> parseProfiles(String raw) {
        Set<String> names = new LinkedHashSet<>();
        for (String name : raw.split(",")) {
            String trimmed = name.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty()) {
                names.add(trimmed);
            }
        }
        return names;
    }
}
