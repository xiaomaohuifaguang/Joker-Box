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

    @Schema(description = "审批人分配策略编码（applicant_self / specified / random / prev_choose）")
    private String assigneeStrategy;

    @Schema(description = "审批办理模式编码（single / claim / countersign / sequential_countersign / or_sign）")
    private String approvalMode;

    @Schema(description = "是否需要上一节点办理人选择审批人")
    private boolean chooseRequired;

    @Schema(description = "选人时是否允许多选（true 多选，false 单选）")
    private boolean chooseMultiple;

    @Schema(description = "BPMN 节点 ID")
    private String nodeId;

    @Schema(description = "节点名称")
    private String nodeName;

    @Schema(description = "可选候选人列表（仅 chooseRequired=true 时有值）")
    private List<UserSelectorVO> candidateUsers;

}
