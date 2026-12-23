package com.cat.simple.process.model.vo;

import com.cat.simple.form.model.vo.DynamicFormVO;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/**
 * 任务表单渲染数据视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "任务表单渲染数据")
public class TaskFormVO {

    @Schema(hidden = true, description = "节点独立表单（预留扩展口，当前未启用节点独立表单时恒为 null）")
    private DynamicFormVO nodeForm;

    @Schema(description = "全局主表单（含字段定义、节点字段权限、当前填报值、分组与联动规则；当前场景下表单统一落位在此字段）")
    private DynamicFormVO globalForm;

}
