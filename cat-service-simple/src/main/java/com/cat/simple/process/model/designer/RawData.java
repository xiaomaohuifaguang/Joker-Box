package com.cat.simple.process.model.designer;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程设计器画布原始数据（支持无损透传任意前端画布扩展属性）
 */
@Data
@Schema(description = "流程设计器画布数据")
public class RawData {

    @Schema(description = "节点列表")
    private List<DesignerNode> nodes;

    @Schema(description = "连线列表")
    private List<DesignerEdge> edges;

    @JsonIgnore
    @Schema(hidden = true)
    private Map<String, Object> extra = new LinkedHashMap<>();

    @JsonAnyGetter
    public Map<String, Object> getExtra() {
        return extra;
    }

    @JsonAnySetter
    public void putExtra(String key, Object value) {
        this.extra.put(key, value);
    }

}
