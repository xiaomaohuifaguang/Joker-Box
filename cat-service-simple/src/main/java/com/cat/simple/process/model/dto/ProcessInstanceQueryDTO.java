package com.cat.simple.process.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 流程实例分页查询入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "流程实例分页查询入参")
public class ProcessInstanceQueryDTO extends PageQuery {

    @Schema(description = "查询视角：0-草稿 / 1-我发起的(进行中) / 2-审批待办 / 3-审批待认领 / 4-我已办的 / 5-我发起的(全部) / 6-申请中心待办",
            example = "2")
    private String type;

    @Schema(description = "流程分类编码")
    private String processCategory;

    @Schema(description = "流程定义 ID")
    private Integer processDefinitionId;

    @Schema(description = "流程状态（0-草稿 / 1-审批中 / 10-已完成 / 11-已终止 / 20-已挂起）")
    private String processStatus;

    @Schema(description = "创建时间起始（yyyy-MM-dd HH:mm:ss）")
    private String startTime;

    @Schema(description = "创建时间结束（yyyy-MM-dd HH:mm:ss）")
    private String endTime;

    /**
     * 归一化非法查询视角，非法值统一归一为 {@code -1}（返回空集）
     */
    public String normalizedType() {
        if (type == null) {
            return "-1";
        }
        return switch (type) {
            case "0", "1", "2", "3", "4", "5", "6" -> type;
            default -> "-1";
        };
    }

}
