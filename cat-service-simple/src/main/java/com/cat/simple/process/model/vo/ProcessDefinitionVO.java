package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程定义摘要视图（用于列表与分页返回，零深层嵌套）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程定义摘要信息")
public class ProcessDefinitionVO {

    @Schema(description = "流程定义 ID")
    private Integer id;

    @Schema(description = "Flowable 流程定义 Key")
    private String processKey;

    @Schema(description = "流程分类编码")
    private String processCategory;

    @Schema(description = "流程定义名称")
    private String processName;

    @Schema(description = "流程描述")
    private String processDescription;

    @Schema(description = "当前版本（DRAFT / 1 / 2 ...）")
    private String version;

    @Schema(description = "状态：0-草稿 / 1-已发布 / -1-已停用")
    private String status;

    @Schema(description = "创建人用户 ID")
    private String createBy;

    @Schema(description = "创建人昵称")
    private String createByName;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "是否可删除（仅从未发布过的草稿可删除）")
    private Boolean deletable;

}
