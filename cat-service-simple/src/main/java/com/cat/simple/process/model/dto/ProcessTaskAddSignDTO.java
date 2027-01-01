package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.util.List;
import java.util.Map;

/**
 * 任务加签入参（支持前加签、后加签与多实例并加签）
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "任务加签入参")
public class ProcessTaskAddSignDTO extends ProcessTaskActionDTO {

    @NotBlank(message = "加签方式不能为空")
    @Schema(description = "加签方式（before-前加签 / after-后加签 / parallel-并加签）",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "before")
    private String addSignType;

    @NotNull(message = "加签目标用户列表不能为空")
    @Schema(description = "加签目标用户 ID 列表（前/后加签按此顺序依次审批，至少包含 1 名用户）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private List<Integer> targetUserIds;

    @Schema(description = "全局表单数据（可选，后加签场景可同步保存已填写的表单值）")
    private Map<String, Object> globalFormData;

}
