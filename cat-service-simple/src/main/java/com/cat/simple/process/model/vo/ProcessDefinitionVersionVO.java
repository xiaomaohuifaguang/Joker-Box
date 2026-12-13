package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程定义历史版本摘要视图（不暴露大体积 XML 与画布 JSON）
 */
@Data
@Accessors(chain = true)
@Schema(description = "流程定义历史版本摘要")
public class ProcessDefinitionVersionVO {

    @Schema(description = "快照记录 ID")
    private Long id;

    @Schema(description = "流程定义 ID")
    private Integer processDefinitionId;

    @Schema(description = "版本号（1 / 2 / 3 ...）")
    private String version;

    @Schema(description = "创建人用户 ID")
    private String createBy;

    @Schema(description = "创建人昵称")
    private String createByName;

    @Schema(description = "发布时间")
    private LocalDateTime createTime;

}
