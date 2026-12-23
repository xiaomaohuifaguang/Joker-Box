package com.cat.simple.process.exception;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.simple.process.model.vo.ProcessValidationIssueVO;

import java.io.Serial;
import java.util.List;

/**
 * 流程定义发布前结构化校验异常
 * <p>
 * 继承 {@link BaseBusinessException} 以兼容既有调用，并携带全量收集的 {@code errors} 与 {@code warnings}
 * 供前端展示与画布精准定位。
 * </p>
 */
public class ProcessValidationException extends BaseBusinessException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final List<ProcessValidationIssueVO> errors;
    private final List<ProcessValidationIssueVO> warnings;

    public ProcessValidationException(List<ProcessValidationIssueVO> errors,
                                      List<ProcessValidationIssueVO> warnings) {
        super(HttpResultStatus.BAD_REQUEST.code(), buildSummaryMessage(errors));
        this.errors = errors == null ? List.of() : List.copyOf(errors);
        this.warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public List<ProcessValidationIssueVO> getErrors() {
        return errors;
    }

    public List<ProcessValidationIssueVO> getWarnings() {
        return warnings;
    }

    private static String buildSummaryMessage(List<ProcessValidationIssueVO> errors) {
        if (errors == null || errors.isEmpty()) {
            return HttpResultStatus.BAD_REQUEST.msg();
        }
        String first = errors.get(0).getMessage();
        return errors.size() == 1 ? first : first + "（共 " + errors.size() + " 处校验未通过）";
    }

}
