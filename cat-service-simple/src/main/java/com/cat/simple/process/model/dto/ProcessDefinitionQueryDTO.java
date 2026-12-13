package com.cat.simple.process.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 流程定义分页查询入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "流程定义分页查询入参")
public class ProcessDefinitionQueryDTO extends PageQuery {

    @Schema(description = "流程分类编码（default / oa）")
    private String processCategory;

}
