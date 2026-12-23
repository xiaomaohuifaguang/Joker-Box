package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 流程定义发布预校验结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "流程定义发布预校验结果")
public class ProcessValidationResultVO {

    @Schema(description = "是否可发布（errors 为空时为 true，warnings 不阻断发布）")
    private boolean valid;

    @Schema(description = "阻断发布的错误列表")
    private List<ProcessValidationIssueVO> errors;

    @Schema(description = "非阻断风险提醒列表")
    private List<ProcessValidationIssueVO> warnings;

    public static ProcessValidationResultVO of(List<ProcessValidationIssueVO> errors,
                                               List<ProcessValidationIssueVO> warnings) {
        List<ProcessValidationIssueVO> safeErrors = errors == null ? List.of() : List.copyOf(errors);
        List<ProcessValidationIssueVO> safeWarnings = warnings == null ? List.of() : List.copyOf(warnings);
        return new ProcessValidationResultVO(safeErrors.isEmpty(), safeErrors, safeWarnings);
    }

}
