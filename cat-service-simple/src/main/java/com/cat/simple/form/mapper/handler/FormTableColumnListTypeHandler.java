package com.cat.simple.form.mapper.handler;

import com.cat.simple.form.model.schema.DynamicFormTableColumn;
import com.fasterxml.jackson.core.type.TypeReference;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;
import org.springframework.util.StringUtils;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code cat_dynamic_form_field.columns} 动态表格列定义 JSON 类型处理器
 */
@MappedTypes(List.class)
@MappedJdbcTypes({JdbcType.VARCHAR, JdbcType.LONGVARCHAR, JdbcType.OTHER})
public class FormTableColumnListTypeHandler extends BaseTypeHandler<List<DynamicFormTableColumn>> {

    private static final TypeReference<List<DynamicFormTableColumn>> LIST_TYPE = new TypeReference<>() {
    };

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, List<DynamicFormTableColumn> parameter, JdbcType jdbcType)
            throws SQLException {
        try {
            ps.setString(i, FormJsonCodec.MAPPER.writeValueAsString(parameter));
        } catch (Exception ex) {
            throw new SQLException("序列化动态表格列定义 JSON 失败", ex);
        }
    }

    @Override
    public List<DynamicFormTableColumn> getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public List<DynamicFormTableColumn> getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public List<DynamicFormTableColumn> getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    static List<DynamicFormTableColumn> parse(String json) throws SQLException {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<DynamicFormTableColumn> list = FormJsonCodec.MAPPER.readValue(json, LIST_TYPE);
            return list == null ? new ArrayList<>() : list;
        } catch (Exception ex) {
            throw new SQLException("反序列化动态表格列定义 JSON 失败: " + json, ex);
        }
    }

}
