package com.cat.simple.form.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 动态表单详情与列表视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "动态表单视图对象")
public class DynamicFormVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "表单 ID")
    private String id;

    @Schema(description = "表单名称")
    private String name;

    @Schema(description = "表单描述")
    private String description;

    @Schema(description = "版本号（DRAFT 或发布数字版本）")
    private String version;

    @Schema(description = "状态（0 草稿 / 1 已发布 / -1 已停用）")
    private String status;

    @Schema(description = "创建人 ID")
    private String createBy;

    @Schema(description = "创建人昵称")
    private String createByName;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "未分组字段列表")
    private List<DynamicFormFieldVO> fields;

    @Schema(description = "字段分组列表")
    private List<DynamicFormFieldGroupVO> groups;

    @Schema(description = "字段联动规则列表")
    private List<DynamicFormLinkageRuleVO> linkageRules;

    @Schema(description = "关联表单实例 ID（实例详情回填时有值）")
    private String formInstanceId;

}
