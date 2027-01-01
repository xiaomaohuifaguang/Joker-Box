package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 审批中心「抄送我的」分页查询入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "审批中心抄送我的分页查询入参")
public class ProcessCcQueryDTO extends ProcessQueryBaseDTO {

    @Schema(description = "阅读状态筛选：0-未读 / 1-已读 / 留空-全部", example = "0")
    private String readStatus;

}
