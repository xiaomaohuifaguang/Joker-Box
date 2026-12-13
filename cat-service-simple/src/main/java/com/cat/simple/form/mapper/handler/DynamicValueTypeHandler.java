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
 * 动态值类型处理器（兼容历史 {@code DefaultValueTypeHandler}）。
 * <p>
 * 写入时：字符串原样落库（不额外包裹 JSON 引号），非字符串对象/数组走 Jackson 序列化；
 * 读取时：仅以 {@code &#123;} 或 {@code [} 开头的值反序列化为标准 JDK {@code Map}/{@code List}，普通字符串原样返回。
 */
@Slf4j
@MappedTypes(Object.class)
@MappedJdbcTypes({JdbcType.VARCHAR, JdbcType.LONGVARCHAR, JdbcType.OTHER})
public class DynamicValueTypeHandler extends BaseTypeHandler<Object> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Object parameter, JdbcType jdbcType)
            throws SQLException {
        if (parameter instanceof String str) {
            ps.setString(i, str);
            return;
        }
        try {
            ps.setString(i, FormJsonCodec.MAPPER.writeValueAsString(parameter));
        } catch (Exception ex) {
            throw new SQLException("序列化动态表单值失败", ex);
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

    static Object parse(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
            return raw;
        }
        try {
            return FormJsonCodec.MAPPER.readValue(trimmed, Object.class);
        } catch (Exception ex) {
            log.warn("[DynamicForm] DynamicValueTypeHandler 解析 JSON 失败，回退原始字符串: {}", trimmed);
            return raw;
        }
    }

}
