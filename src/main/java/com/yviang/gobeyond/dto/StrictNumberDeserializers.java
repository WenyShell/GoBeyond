package com.yviang.gobeyond.dto;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Jackson 3（{@code tools.jackson.*}）严格整数反序列化器集合。
 *
 * <p>用于需要强类型整数校验的请求 DTO（如下单人数、来源 ID 等），显式拒绝浮点数（如 {@code 1.5}）、
 * 布尔值及对象/数组隐式强转；空白字符串与 JSON {@code null} 统一反序列化为 {@code null}，
 * 非法格式触发反序列化异常并由 {@code GlobalExceptionHandler} 收敛为 HTTP 400。</p>
 */
public final class StrictNumberDeserializers {

    private StrictNumberDeserializers() {
    }

    /**
     * 严格 {@link Integer} 反序列化器：仅接受 JSON 整数 Token 或纯整数字符串。
     */
    public static class StrictIntegerDeserializer extends ValueDeserializer<Integer> {

        /**
         * 将当前 JSON Token 严格反序列化为 {@link Integer}。
         *
         * @param p    Jackson 3 解析器
         * @param ctxt 反序列化上下文
         * @return 合法整数值，或当 Token 为 {@code null}/空白串时返回 {@code null}
         */
        @Override
        public Integer deserialize(JsonParser p, DeserializationContext ctxt) {
            JsonToken token = p.currentToken();
            if (token == JsonToken.VALUE_NULL) {
                return null;
            }
            if (token == JsonToken.VALUE_NUMBER_INT) {
                return p.getIntValue();
            }
            if (token == JsonToken.VALUE_STRING) {
                String text = p.getString();
                if (text == null || text.trim().isEmpty()) {
                    return null;
                }
                String trimmed = text.trim();
                // 仅允许可选负号加纯十进制数字，杜绝小数点或科学计数法混入
                if (!trimmed.matches("^-?\\d+$")) {
                    throw ctxt.weirdStringException(trimmed, Integer.class, "必须为整数");
                }
                try {
                    return Integer.parseInt(trimmed);
                } catch (NumberFormatException ex) {
                    throw ctxt.weirdStringException(trimmed, Integer.class, "整数超出范围");
                }
            }
            return (Integer) ctxt.handleUnexpectedToken(Integer.class, p);
        }
    }

    /**
     * 严格 {@link Long} 反序列化器：仅接受 JSON 整数 Token 或纯整数字符串。
     */
    public static class StrictLongDeserializer extends ValueDeserializer<Long> {

        /**
         * 将当前 JSON Token 严格反序列化为 {@link Long}。
         *
         * @param p    Jackson 3 解析器
         * @param ctxt 反序列化上下文
         * @return 合法长整数值，或当 Token 为 {@code null}/空白串时返回 {@code null}
         */
        @Override
        public Long deserialize(JsonParser p, DeserializationContext ctxt) {
            JsonToken token = p.currentToken();
            if (token == JsonToken.VALUE_NULL) {
                return null;
            }
            if (token == JsonToken.VALUE_NUMBER_INT) {
                return p.getLongValue();
            }
            if (token == JsonToken.VALUE_STRING) {
                String text = p.getString();
                if (text == null || text.trim().isEmpty()) {
                    return null;
                }
                String trimmed = text.trim();
                if (!trimmed.matches("^-?\\d+$")) {
                    throw ctxt.weirdStringException(trimmed, Long.class, "必须为整数");
                }
                try {
                    return Long.parseLong(trimmed);
                } catch (NumberFormatException ex) {
                    throw ctxt.weirdStringException(trimmed, Long.class, "整数超出范围");
                }
            }
            return (Long) ctxt.handleUnexpectedToken(Long.class, p);
        }
    }
}
