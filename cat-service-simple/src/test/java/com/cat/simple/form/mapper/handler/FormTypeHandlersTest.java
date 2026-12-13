package com.cat.simple.form.mapper.handler;

import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.schema.DynamicFormOptionMapping;
import com.cat.simple.form.model.schema.DynamicFormOptionSource;
import com.cat.simple.form.model.schema.DynamicFormTableColumn;
import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 动态表单域 6 个 Jackson TypeHandler 单元测试
 */
@DisplayName("动态表单 Jackson TypeHandler 单元测试")
class FormTypeHandlersTest {

    @Test
    @DisplayName("DynamicValueTypeHandler 应保持普通字符串原样读写并正确编解码 Map/List 与非法 JSON 回退")
    void dynamicValueTypeHandlerShouldHandleRawStringJsonAndFallback() throws Exception {
        DynamicValueTypeHandler handler = new DynamicValueTypeHandler();
        PreparedStatement ps = mock(PreparedStatement.class);

        handler.setNonNullParameter(ps, 1, "plain-text", JdbcType.VARCHAR);
        verify(ps).setString(1, "plain-text");

        handler.setNonNullParameter(ps, 2, List.of("a", "b"), JdbcType.VARCHAR);
        verify(ps).setString(2, "[\"a\",\"b\"]");

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("col")).thenReturn("hello", "[\"x\",\"y\"]", "{\"k\":1}", "{bad-json", null);
        assertThat(handler.getNullableResult(rs, "col")).isEqualTo("hello");
        assertThat(handler.getNullableResult(rs, "col")).isEqualTo(List.of("x", "y"));
        assertThat(handler.getNullableResult(rs, "col")).isEqualTo(Map.of("k", 1));
        assertThat(handler.getNullableResult(rs, "col")).isEqualTo("{bad-json");
        assertThat(handler.getNullableResult(rs, "col")).isNull();

        when(rs.getString(1)).thenReturn("raw");
        assertThat(handler.getNullableResult(rs, 1)).isEqualTo("raw");

        CallableStatement cs = mock(CallableStatement.class);
        when(cs.getString(1)).thenReturn("[\"c\"]");
        assertThat(handler.getNullableResult(cs, 1)).isEqualTo(List.of("c"));
    }

    @Test
    @DisplayName("JsonValueTypeHandler 应正确序列化并兼容历史双引号脏字符串与非法回退")
    void jsonValueTypeHandlerShouldHandleQuotedLegacyStrings() throws Exception {
        JsonValueTypeHandler handler = new JsonValueTypeHandler();
        PreparedStatement ps = mock(PreparedStatement.class);
        handler.setNonNullParameter(ps, 1, Map.of("span", 12), JdbcType.VARCHAR);
        verify(ps).setString(1, "{\"span\":12}");

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("v")).thenReturn(
                "\"\\\"aaa\\\"\"",
                "true",
                "12",
                "{\"a\":1}",
                "not-json",
                ""
        );
        assertThat(handler.getNullableResult(rs, "v")).isEqualTo("aaa");
        assertThat(handler.getNullableResult(rs, "v")).isEqualTo(Boolean.TRUE);
        assertThat(handler.getNullableResult(rs, "v")).isEqualTo(12);
        assertThat(handler.getNullableResult(rs, "v")).isEqualTo(Map.of("a", 1));
        assertThat(handler.getNullableResult(rs, "v")).isEqualTo("not-json");
        assertThat(handler.getNullableResult(rs, "v")).isNull();

        when(rs.getString(1)).thenReturn("[1,2]");
        assertThat(handler.getNullableResult(rs, 1)).isEqualTo(List.of(1, 2));

        CallableStatement cs = mock(CallableStatement.class);
        when(cs.getString(1)).thenReturn(null);
        assertThat(handler.getNullableResult(cs, 1)).isNull();
    }

    @Test
    @DisplayName("FormDataMapTypeHandler 应始终返回可变 Map 并对非法 JSON 容错")
    void formDataMapTypeHandlerShouldParseMapAndFallbackEmpty() throws Exception {
        FormDataMapTypeHandler handler = new FormDataMapTypeHandler();
        PreparedStatement ps = mock(PreparedStatement.class);
        handler.setNonNullParameter(ps, 1, Map.of("f1", "v1"), JdbcType.VARCHAR);
        verify(ps).setString(1, "{\"f1\":\"v1\"}");

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("data")).thenReturn("{\"f1\":\"v1\"}", "", "{broken");
        assertThat(handler.getNullableResult(rs, "data")).containsEntry("f1", "v1");
        assertThat(handler.getNullableResult(rs, "data")).isEmpty();
        assertThat(handler.getNullableResult(rs, "data")).isEmpty();

        when(rs.getString(1)).thenReturn("{\"n\":2}");
        assertThat(handler.getNullableResult(rs, 1)).containsEntry("n", 2);

        CallableStatement cs = mock(CallableStatement.class);
        when(cs.getString(1)).thenReturn(null);
        assertThat(handler.getNullableResult(cs, 1)).isEmpty();
    }

    @Test
    @DisplayName("FormOptionListTypeHandler / FormOptionSourceTypeHandler / FormTableColumnListTypeHandler 应精确编解码强类型结构")
    void typedJsonHandlersShouldRoundTripAndRejectMalformedJson() throws Exception {
        FormOptionListTypeHandler optHandler = new FormOptionListTypeHandler();
        PreparedStatement ps = mock(PreparedStatement.class);
        List<DynamicFormOption> options = List.of(
                new DynamicFormOption().setLabel("男").setValue("1")
                        .setChildren(List.of(new DynamicFormOption().setLabel("子项").setValue("1-1")))
        );
        optHandler.setNonNullParameter(ps, 1, options, JdbcType.VARCHAR);
        verify(ps).setString(eq(1), org.mockito.ArgumentMatchers.contains("\"label\":\"男\""));

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("options")).thenReturn("[{\"label\":\"男\",\"value\":\"1\",\"unknownField\":true}]", "");
        List<DynamicFormOption> parsedOpts = optHandler.getNullableResult(rs, "options");
        assertThat(parsedOpts).hasSize(1);
        assertThat(parsedOpts.getFirst().getValue()).isEqualTo("1");
        assertThat(optHandler.getNullableResult(rs, "options")).isEmpty();
        assertThatThrownBy(() -> FormOptionListTypeHandler.parse("{bad")).isInstanceOf(SQLException.class);

        FormOptionSourceTypeHandler srcHandler = new FormOptionSourceTypeHandler();
        DynamicFormOptionSource source = new DynamicFormOptionSource()
                .setType("API").setUrl("/code-table/options").setMethod("GET")
                .setMapping(new DynamicFormOptionMapping("$", "label", "value", null));
        srcHandler.setNonNullParameter(ps, 2, source, JdbcType.VARCHAR);
        when(rs.getString("src")).thenReturn("{\"type\":\"API\",\"url\":\"/a\",\"method\":\"GET\"}", "");
        assertThat(srcHandler.getNullableResult(rs, "src").getUrl()).isEqualTo("/a");
        assertThat(srcHandler.getNullableResult(rs, "src")).isNull();
        assertThatThrownBy(() -> FormOptionSourceTypeHandler.parse("{bad")).isInstanceOf(SQLException.class);

        FormTableColumnListTypeHandler colHandler = new FormTableColumnListTypeHandler();
        colHandler.setNonNullParameter(ps, 3, List.of(new DynamicFormTableColumn("name", "名称")), JdbcType.VARCHAR);
        when(rs.getString("cols")).thenReturn("[{\"key\":\"name\",\"title\":\"名称\"}]", "");
        assertThat(colHandler.getNullableResult(rs, "cols")).hasSize(1);
        assertThat(colHandler.getNullableResult(rs, "cols")).isEmpty();
        assertThatThrownBy(() -> FormTableColumnListTypeHandler.parse("{bad")).isInstanceOf(SQLException.class);
    }

}
