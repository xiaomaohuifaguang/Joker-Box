package com.cat.common.model.page;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResultStatus;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 游标令牌编解码工具（纯 JDK 零外部依赖，URL 安全的 Base64URL 不透明编码）。
 * <p>
 * 支持保留基础类型（{@code Long} / {@code Double} / {@code Boolean} / {@code String} / {@code null}）的任意排序元组，
 * 既可直接承载 OpenSearch {@code search_after} 的 {@code FieldValue} 列表，也可与 MySQL Keyset 游标（如 {@code (createTime, id)}）
 * 双向无缝互通。
 */
public final class CursorCodec {

    private static final String INVALID_CURSOR_MSG = "游标参数格式非法";

    private CursorCodec() {
    }

    /**
     * 将任意排序值元组编码为不透明 Base64URL 游标令牌
     */
    public static String encodeValues(List<?> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (Object value : values) {
            if (value == null) {
                sb.append("N0:");
            } else if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
                String text = String.valueOf(((Number) value).longValue());
                sb.append('L').append(text.length()).append(':').append(text);
            } else if (value instanceof Float || value instanceof Double) {
                double d = ((Number) value).doubleValue();
                if (!Double.isFinite(d)) {
                    throw new IllegalArgumentException("游标浮点值必须为有限数: " + d);
                }
                String text = Double.toString(d);
                sb.append('D').append(text.length()).append(':').append(text);
            } else if (value instanceof Boolean b) {
                String text = b.toString();
                sb.append('B').append(text.length()).append(':').append(text);
            } else if (value instanceof String s) {
                sb.append('S').append(s.length()).append(':').append(s);
            } else {
                throw new IllegalArgumentException("不支持的游标值类型: " + value.getClass().getName());
            }
        }
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 将游标令牌解码为原始类型列表（{@code Long} / {@code Double} / {@code Boolean} / {@code String} / {@code null}）；
     * 格式非法或被篡改时抛出 {@code 400} 业务异常。
     */
    public static List<Object> decodeValues(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return List.of();
        }
        String raw;
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(cursor.trim());
            raw = new String(bytes, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw invalidCursor();
        }
        if (raw.isEmpty()) {
            throw invalidCursor();
        }

        List<Object> values = new ArrayList<>();
        int pos = 0;
        int totalLen = raw.length();
        while (pos < totalLen) {
            char tag = raw.charAt(pos++);
            int colon = raw.indexOf(':', pos);
            if (colon <= pos) {
                throw invalidCursor();
            }
            int len;
            try {
                len = Integer.parseInt(raw.substring(pos, colon));
            } catch (NumberFormatException ex) {
                throw invalidCursor();
            }
            int payloadStart = colon + 1;
            int payloadEnd = payloadStart + len;
            if (len < 0 || payloadEnd > totalLen) {
                throw invalidCursor();
            }
            String payload = raw.substring(payloadStart, payloadEnd);
            pos = payloadEnd;

            switch (tag) {
                case 'L' -> {
                    try {
                        values.add(Long.valueOf(payload));
                    } catch (NumberFormatException ex) {
                        throw invalidCursor();
                    }
                }
                case 'D' -> {
                    try {
                        double d = Double.parseDouble(payload);
                        if (!Double.isFinite(d)) {
                            throw invalidCursor();
                        }
                        values.add(d);
                    } catch (NumberFormatException ex) {
                        throw invalidCursor();
                    }
                }
                case 'B' -> {
                    if ("true".equals(payload)) {
                        values.add(Boolean.TRUE);
                    } else if ("false".equals(payload)) {
                        values.add(Boolean.FALSE);
                    } else {
                        throw invalidCursor();
                    }
                }
                case 'S' -> values.add(payload);
                case 'N' -> {
                    if (len != 0) {
                        throw invalidCursor();
                    }
                    values.add(null);
                }
                default -> throw invalidCursor();
            }
        }
        if (values.isEmpty()) {
            throw invalidCursor();
        }
        return values;
    }

    /**
     * 编码单主键游标（如自增整数 ID）
     */
    public static String encodeId(Number id) {
        if (id == null) {
            return null;
        }
        return encodeValues(List.of(id.longValue()));
    }

    /**
     * 解码单 {@code Integer} 主键游标
     */
    public static Integer decodeIntId(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        List<Object> values = decodeValues(cursor);
        if (values.size() != 1 || !(values.getFirst() instanceof Long idLong)) {
            throw invalidCursor();
        }
        return toSafeInt(idLong);
    }

    /**
     * 编码 {@code (LocalDateTime, Integer)} 复合游标。
     * <p>
     * 时间戳按 {@link ZoneOffset#UTC} 转为毫秒数，与 OpenSearch 解析无时区 {@code yyyy-MM-dd HH:mm:ss}
     * 日期字段返回的 {@code epoch_millis} 保持严格一致，确保 OpenSearch 与 MySQL 降级链路游标无缝互通。
     */
    public static String encodeTimeAndId(LocalDateTime time, Integer id) {
        if (id == null) {
            return null;
        }
        Long epochMillis = time == null ? null : time.toInstant(ZoneOffset.UTC).toEpochMilli();
        List<Object> tuple = new ArrayList<>(2);
        tuple.add(epochMillis);
        tuple.add((long) id);
        return encodeValues(tuple);
    }

    /**
     * 解码 {@code (LocalDateTime, Integer)} 复合游标
     */
    public static TimeIdCursor decodeTimeAndIntId(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        List<Object> values = decodeValues(cursor);
        if (values.size() != 2 || !(values.get(1) instanceof Long idLong)) {
            throw invalidCursor();
        }
        Object first = values.getFirst();
        LocalDateTime time;
        if (first == null) {
            time = null;
        } else if (first instanceof Long millis) {
            time = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneOffset.UTC);
        } else {
            throw invalidCursor();
        }
        return new TimeIdCursor(time, toSafeInt(idLong));
    }

    private static Integer toSafeInt(long value) {
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw invalidCursor();
        }
        return (int) value;
    }

    private static BaseBusinessException invalidCursor() {
        return new BaseBusinessException(HttpResultStatus.BAD_REQUEST, INVALID_CURSOR_MSG);
    }

    /**
     * 解码后的时间 + 整型主键复合游标
     */
    public record TimeIdCursor(LocalDateTime time, Integer id) {
    }

}
