package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 拒绝任务（终止流程）入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "拒绝任务入参")
public class ProcessTaskRejectDTO extends ProcessTaskActionDTO {

}
