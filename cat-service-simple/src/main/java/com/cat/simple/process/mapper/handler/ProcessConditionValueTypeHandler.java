package com.cat.simple.process.mapper.handler;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;

/**
 * 网关条件节点比较值动态类型 TypeHandler（纯 Jackson 实现）
 * <p>
 * 写入时：标量（String / Number / Boolean）存文本，结构化值（Collection / Map / Array）存 JSON 字符串；
 * 读取时：自动识别 JSON 数组/对象并还原为 {@code List}/{@code Map}，兼容旧库已有标量文本与 JSON 文本。
 * </p>
 */
@MappedTypes(Object.class)
public class ProcessConditionValueTypeHandler extends BaseTypeHandler<Object> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Object parameter, JdbcType jdbcType)
            throws SQLException {
        if (parameter instanceof String str) {
            ps.setString(i, str);
        } else if (parameter instanceof Number || parameter instanceof Boolean) {
            ps.setString(i, String.valueOf(parameter));
        } else if (parameter instanceof Collection<?> || parameter instanceof Map<?, ?> || parameter.getClass().isArray()) {
            try {
                ps.setString(i, ProcessJsonCodec.MAPPER.writeValueAsString(parameter));
            } catch (Exception e) {
                throw new SQLException("序列化网关条件结构化比较值失败", e);
            }
        } else {
            ps.setString(i, String.valueOf(parameter));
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

    private Object parse(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return raw;
        }
        if ((trimmed.startsWith("[") && trimmed.endsWith("]"))
                || (trimmed.startsWith("{") && trimmed.endsWith("}"))) {
            try {
                return ProcessJsonCodec.MAPPER.readValue(trimmed, Object.class);
            } catch (Exception ignored) {
                return raw;
            }
        }
        return raw;
    }

}
