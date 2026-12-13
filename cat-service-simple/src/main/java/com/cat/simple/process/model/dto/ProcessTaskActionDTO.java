package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 运行态流程任务操作抽象基类
 * <p>
 * 强制每个任务操作定义独立具名子类，后端统一凭 {@code taskId} 反查任务与所属流程实例，
 * 从源头消除冗余入参与跨实例越权风险。
 * </p>
 */
@Data
@Accessors(chain = true)
@Schema(description = "流程任务操作公共基类")
public abstract class ProcessTaskActionDTO {

    @NotBlank(message = "任务 ID 不能为空")
    @Schema(description = "Flowable 任务 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String taskId;

    @Schema(description = "审批意见/操作备注")
    private String remark;

}
