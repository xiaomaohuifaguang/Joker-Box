package com.cat.simple.process.mapper.handler;

import com.cat.simple.process.model.designer.DesignerEdge;
import com.cat.simple.process.model.designer.DesignerNode;
import com.cat.simple.process.model.designer.RawData;
import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@DisplayName("Process TypeHandler 单元测试")
class ProcessTypeHandlersTest {

    @Test
    @DisplayName("ProcessRawDataTypeHandler：RawData 序列化与反序列化往返一致")
    void rawDataRoundTrip() throws Exception {
        ProcessRawDataTypeHandler handler = new ProcessRawDataTypeHandler();
        RawData rawData = new RawData();
        DesignerNode node = new DesignerNode();
        node.setId("start1");
        node.setType("startEvent");
        node.setData(Map.of("label", "开始"));
        DesignerEdge edge = new DesignerEdge();
        edge.setId("f1");
        edge.setSource("start1");
        edge.setTarget("end1");
        edge.setSourceHandle("bottom-right");
        edge.setTargetHandle("top-left");
        edge.setLabel("同意");
        edge.putExtra("animated", true);
        rawData.setNodes(List.of(node));
        rawData.setEdges(List.of(edge));
        rawData.putExtra("viewport", Map.of("zoom", 1));

        PreparedStatement ps = mock(PreparedStatement.class);
        handler.setNonNullParameter(ps, 1, rawData, JdbcType.VARCHAR);
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(ps).setString(eq(1), captor.capture());

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("raw_data")).thenReturn(captor.getValue());
        RawData parsed = handler.getNullableResult(rs, "raw_data");

        assertNotNull(parsed);
        assertEquals(1, parsed.getNodes().size());
        assertEquals("start1", parsed.getNodes().get(0).getId());
        assertEquals(1, parsed.getEdges().size());
        assertEquals("f1", parsed.getEdges().get(0).getId());
        assertEquals("bottom-right", parsed.getEdges().get(0).getSourceHandle());
        assertEquals("top-left", parsed.getEdges().get(0).getTargetHandle());
        assertEquals("同意", parsed.getEdges().get(0).getLabel());
        assertEquals(Boolean.TRUE, parsed.getEdges().get(0).getExtra().get("animated"));
        assertNotNull(parsed.getExtra().get("viewport"));
    }

    @Test
    @DisplayName("ProcessConditionValueTypeHandler：支持标量、数组、对象与畸形文本兜底")
    void conditionValueReadWrite() throws Exception {
        ProcessConditionValueTypeHandler handler = new ProcessConditionValueTypeHandler();
        PreparedStatement ps = mock(PreparedStatement.class);

        handler.setNonNullParameter(ps, 1, List.of("A", "B"), JdbcType.VARCHAR);
        verify(ps).setString(1, "[\"A\",\"B\"]");

        handler.setNonNullParameter(ps, 2, 100, JdbcType.VARCHAR);
        verify(ps).setString(2, "100");

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("v_list")).thenReturn("[\"A\",\"B\"]");
        when(rs.getString("v_map")).thenReturn("{\"k\":1}");
        when(rs.getString("v_scalar")).thenReturn("100");
        when(rs.getString("v_broken")).thenReturn("[not-json]");
        when(rs.getString("v_null")).thenReturn(null);

        assertEquals(List.of("A", "B"), handler.getNullableResult(rs, "v_list"));
        assertInstanceOf(Map.class, handler.getNullableResult(rs, "v_map"));
        assertEquals("100", handler.getNullableResult(rs, "v_scalar"));
        assertEquals("[not-json]", handler.getNullableResult(rs, "v_broken"));
        assertNull(handler.getNullableResult(rs, "v_null"));
    }

}
