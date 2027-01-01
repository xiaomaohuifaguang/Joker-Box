package com.cat.simple.process.model.designer;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 流程设计器画布节点（支持无损透传前端画布扩展属性）
 */
@Data
@Schema(description = "流程画布节点")
public class DesignerNode {

    @Schema(description = "节点 ID")
    private String id;

    @Schema(description = "节点类型（startEvent / endEvent / userTask / serviceTask / ccNode / exclusiveGateway / parallelGateway / inclusiveGateway）")
    private String type;

    @Schema(description = "节点坐标")
    private DesignerPosition position;

    @Schema(description = "节点业务配置数据")
    private Map<String, Object> data;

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
