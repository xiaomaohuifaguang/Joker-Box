package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 申请中心·我的申请流程分页查询入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "申请中心流程分页查询入参")
public class ApplicationInstanceQueryDTO extends ProcessQueryBaseDTO {

    @Schema(description = "列表视角：draft-草稿 / running-审批中 / all-全部（缺省 all）", example = "all")
    private String tab;

}
