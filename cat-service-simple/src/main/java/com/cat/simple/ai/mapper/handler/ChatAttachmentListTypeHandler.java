package com.cat.simple.ai.mapper.handler;

import com.cat.simple.file.model.vo.FileInfoVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;
import org.springframework.util.StringUtils;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.Collections;
import java.util.List;

/**
 * {@code cat_chat_message.files} 字段的 Jackson JSON 类型处理器。
 * <p>
 * 兼容历史 Fastjson2 写入的 {@code yyyy-MM-dd HH:mm:ss} 与 ISO-8601 时间格式，并忽略未知字段，
 * 确保精确反序列化为 {@code List<FileInfoVO>} 而非 {@code LinkedHashMap}。
 */
@MappedTypes(List.class)
@MappedJdbcTypes({JdbcType.VARCHAR, JdbcType.LONGVARCHAR, JdbcType.OTHER})
public class ChatAttachmentListTypeHandler extends BaseTypeHandler<List<FileInfoVO>> {

    private static final DateTimeFormatter WRITE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final DateTimeFormatter FLEXIBLE_READ_FORMATTER = new DateTimeFormatterBuilder()
            .appendPattern("yyyy-MM-dd")
            .optionalStart().appendLiteral('T').optionalEnd()
            .optionalStart().appendLiteral(' ').optionalEnd()
            .appendPattern("HH:mm:ss")
            .optionalStart().appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true).optionalEnd()
            .toFormatter();

    private static final ObjectMapper OBJECT_MAPPER = buildObjectMapper();
    private static final TypeReference<List<FileInfoVO>> LIST_TYPE = new TypeReference<>() {
    };

    private static ObjectMapper buildObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        JavaTimeModule javaTimeModule = new JavaTimeModule();
        javaTimeModule.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(WRITE_FORMATTER));
        javaTimeModule.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer(FLEXIBLE_READ_FORMATTER));
        mapper.registerModule(javaTimeModule);
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper;
    }

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, List<FileInfoVO> parameter, JdbcType jdbcType)
            throws SQLException {
        try {
            ps.setString(i, OBJECT_MAPPER.writeValueAsString(parameter));
        } catch (Exception e) {
            throw new SQLException("序列化对话附件列表 JSON 失败", e);
        }
    }

    @Override
    public List<FileInfoVO> getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public List<FileInfoVO> getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public List<FileInfoVO> getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    private List<FileInfoVO> parse(String json) throws SQLException {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            List<FileInfoVO> list = OBJECT_MAPPER.readValue(json, LIST_TYPE);
            return list == null ? Collections.emptyList() : list;
        } catch (Exception e) {
            throw new SQLException("反序列化对话附件列表 JSON 失败: " + json, e);
        }
    }

}
