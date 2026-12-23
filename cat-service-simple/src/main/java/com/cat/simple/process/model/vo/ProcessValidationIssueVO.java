package com.cat.simple.process.model.vo;

import com.cat.simple.process.constant.ProcessConstants;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.util.StringUtils;

/**
 * 流程定义结构化校验问题项（错误或警告）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "流程定义校验问题项")
public class ProcessValidationIssueVO {

    @Schema(description = "归属层级（GLOBAL / NODE / EDGE）")
    private String scope;

    @Schema(description = "画布节点 ID 或连线 ID（GLOBAL 时为 null）")
    private String targetId;

    @Schema(description = "节点或连线显示名称")
    private String targetName;

    @Schema(description = "出错配置项键名")
    private String field;

    @Schema(description = "面向用户的中文说明")
    private String message;

    public static ProcessValidationIssueVO global(String field, String message) {
        return new ProcessValidationIssueVO(ProcessConstants.VALIDATION_SCOPE_GLOBAL, null, null, field, message);
    }

    public static ProcessValidationIssueVO node(String nodeId, String nodeName, String field, String message) {
        String name = StringUtils.hasText(nodeName) ? nodeName : nodeId;
        return new ProcessValidationIssueVO(ProcessConstants.VALIDATION_SCOPE_NODE, nodeId, name, field, message);
    }

    public static ProcessValidationIssueVO edge(String edgeId, String edgeName, String field, String message) {
        String name = StringUtils.hasText(edgeName) ? edgeName : edgeId;
        return new ProcessValidationIssueVO(ProcessConstants.VALIDATION_SCOPE_EDGE, edgeId, name, field, message);
    }

}
