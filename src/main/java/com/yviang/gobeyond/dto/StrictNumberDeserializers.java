package com.yviang.gobeyond.dto;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * 严格整数反序列化器：拒绝浮点数（如 1.5）、布尔值、对象/数组，空串视为 null
 */
public final class StrictNumberDeserializers {

    private StrictNumberDeserializers() {
    }

    public static class StrictIntegerDeserializer extends ValueDeserializer<Integer> {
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

    public static class StrictLongDeserializer extends ValueDeserializer<Long> {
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
