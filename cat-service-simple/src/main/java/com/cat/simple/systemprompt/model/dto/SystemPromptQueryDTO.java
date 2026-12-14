package com.cat.simple.systemprompt.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 系统提示分页查询入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "系统提示分页查询入参")
public class SystemPromptQueryDTO extends PageQuery {

    @Schema(description = "是否仅查当前未过期提示（true-仅生效中，false/null-全部）")
    private Boolean activeOnly;

}
