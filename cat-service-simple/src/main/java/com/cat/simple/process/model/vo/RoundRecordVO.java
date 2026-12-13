package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 单个节点某审批轮次的处理记录汇总视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "节点轮次处理记录")
public class RoundRecordVO {

    @Schema(description = "审批轮次")
    private Integer round;

    @Schema(description = "该轮次下的处理记录列表")
    private List<ProcessHandleInfoVO> handleInfos;

}
