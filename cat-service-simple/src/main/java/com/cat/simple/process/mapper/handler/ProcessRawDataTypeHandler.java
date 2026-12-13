package com.cat.simple.process.mapper.handler;

import com.cat.simple.process.model.designer.RawData;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * {@link RawData} 与数据库 JSON 列互转的 Jackson TypeHandler
 */
@MappedTypes(RawData.class)
public class ProcessRawDataTypeHandler extends BaseTypeHandler<RawData> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, RawData parameter, JdbcType jdbcType)
            throws SQLException {
        try {
            ps.setString(i, ProcessJsonCodec.MAPPER.writeValueAsString(parameter));
        } catch (Exception e) {
            throw new SQLException("序列化流程画布 RawData 失败", e);
        }
    }

    @Override
    public RawData getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public RawData getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public RawData getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    private RawData parse(String json) throws SQLException {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return ProcessJsonCodec.MAPPER.readValue(json, RawData.class);
        } catch (Exception e) {
            throw new SQLException("反序列化流程画布 RawData 失败", e);
        }
    }

}
