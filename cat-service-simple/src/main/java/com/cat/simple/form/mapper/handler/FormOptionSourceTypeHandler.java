package com.cat.simple.form.mapper.handler;

import com.cat.simple.form.model.schema.DynamicFormOptionSource;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;
import org.springframework.util.StringUtils;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * {@code cat_dynamic_form_field.option_source} 选项数据源 JSON 类型处理器
 */
@MappedTypes(DynamicFormOptionSource.class)
@MappedJdbcTypes({JdbcType.VARCHAR, JdbcType.LONGVARCHAR, JdbcType.OTHER})
public class FormOptionSourceTypeHandler extends BaseTypeHandler<DynamicFormOptionSource> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, DynamicFormOptionSource parameter, JdbcType jdbcType)
            throws SQLException {
        try {
            ps.setString(i, FormJsonCodec.MAPPER.writeValueAsString(parameter));
        } catch (Exception ex) {
            throw new SQLException("序列化表单数据源配置 JSON 失败", ex);
        }
    }

    @Override
    public DynamicFormOptionSource getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public DynamicFormOptionSource getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public DynamicFormOptionSource getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    static DynamicFormOptionSource parse(String json) throws SQLException {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return FormJsonCodec.MAPPER.readValue(json, DynamicFormOptionSource.class);
        } catch (Exception ex) {
            throw new SQLException("反序列化表单数据源配置 JSON 失败: " + json, ex);
        }
    }

}
