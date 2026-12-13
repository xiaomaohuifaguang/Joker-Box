package com.cat.simple.process.model.vo;

import com.cat.simple.system.model.vo.UserSelectorVO;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 下一个用户任务节点预判信息视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "下一个用户任务节点信息")
public class NextUserTaskInfoVO {

    @Schema(description = "审批类型编码（0~9）")
    private int type;

    @Schema(description = "BPMN 节点 ID")
    private String nodeId;

    @Schema(description = "节点名称")
    private String nodeName;

    @Schema(description = "可选候选人列表（仅 CHOOSE / CHOOSE_COUNTERSIGN / CHOOSE_OR_SIGN 类型有值）")
    private List<UserSelectorVO> candidateUsers;

    public NextUserTaskInfoVO(int type, String nodeId, String nodeName) {
        this.type = type;
        this.nodeId = nodeId;
        this.nodeName = nodeName;
    }

}
