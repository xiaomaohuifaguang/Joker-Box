package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程定义历史版本摘要视图（纯元数据，不触碰大体积 XML 与画布 JSON）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程定义历史版本摘要")
public class ProcessDefinitionVersionVO {

    @Schema(description = "版本主键 ID")
    private Long id;

    @Schema(description = "流程定义 ID")
    private Integer processDefinitionId;

    @Schema(description = "版本标识（1 / 2 / 3 ...）")
    private String version;

    @Schema(description = "数字版本号")
    private Integer versionNum;

    @Schema(description = "Flowable 部署 ID")
    private String flowableDeploymentId;

    @Schema(description = "Flowable 流程定义 ID")
    private String flowableProcDefId;

    @Schema(description = "版本发布说明/变更备注")
    private String publishRemark;

    @Schema(description = "发布人用户 ID")
    private String createBy;

    @Schema(description = "发布人昵称")
    private String createByName;

    @Schema(description = "发布时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

}
