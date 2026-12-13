package com.cat.simple.form.mapper.handler;

import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 通用 JSON 值类型处理器（用于 {@code props} / {@code action_value} / {@code trigger_value}）。
 * <p>
 * 写入时统一走 Jackson JSON 序列化；读取时反序列化为标准 JDK 类型（{@code Map}/{@code List}/{@code Number}/{@code Boolean}/{@code String}），
 * 并兼容历史 Fastjson2 偶发残留外层双引号的字符串数据。
 */
@Slf4j
@MappedTypes(Object.class)
@MappedJdbcTypes({JdbcType.VARCHAR, JdbcType.LONGVARCHAR, JdbcType.OTHER})
public class JsonValueTypeHandler extends BaseTypeHandler<Object> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Object parameter, JdbcType jdbcType)
            throws SQLException {
        try {
            ps.setString(i, FormJsonCodec.MAPPER.writeValueAsString(parameter));
        } catch (Exception ex) {
            throw new SQLException("序列化 JSON 值失败", ex);
        }
    }

    @Override
    public Object getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public Object getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public Object getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    static Object parse(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            Object result = FormJsonCodec.MAPPER.readValue(json, Object.class);
            if (result instanceof String s && s.length() >= 2) {
                String trimmed = json.trim();
                if (trimmed.startsWith("\"") && trimmed.endsWith("\"")
                        && s.startsWith("\"") && s.endsWith("\"")) {
                    return s.substring(1, s.length() - 1);
                }
            }
            return result;
        } catch (Exception ex) {
            log.warn("[DynamicForm] JsonValueTypeHandler 解析失败，回退原始文本: {}", json);
            return json;
        }
    }

}
