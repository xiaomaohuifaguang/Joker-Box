package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.util.Map;

/**
 * 受托人回复委派任务入参（可同时附带当前节点表单数据，不强拦未填必填项）
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "回复委派任务入参")
public class ProcessTaskResolveDelegateDTO extends ProcessTaskActionDTO {

    @Schema(description = "受托人补充修改的全局表单数据（可选，字段权限跟随当前节点）")
    private Map<String, Object> globalFormData;

}
