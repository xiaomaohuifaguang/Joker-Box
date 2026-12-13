package com.cat.simple.process.model.designer;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 流程设计器画布连线（显式声明锚点与标签字段，并无损透传任意前端画布扩展属性）
 */
@Data
@Schema(description = "流程画布连线")
public class DesignerEdge {

    @Schema(description = "连线 ID")
    private String id;

    @Schema(description = "源节点 ID")
    private String source;

    @Schema(description = "目标节点 ID")
    private String target;

    @Schema(description = "源节点连接锚点 ID（如网关多分支出口锚点）")
    private String sourceHandle;

    @Schema(description = "目标节点连接锚点 ID")
    private String targetHandle;

    @Schema(description = "连线展示标签")
    private String label;

    @Schema(description = "连线业务数据（条件表达式、规则树、默认分支等）")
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
