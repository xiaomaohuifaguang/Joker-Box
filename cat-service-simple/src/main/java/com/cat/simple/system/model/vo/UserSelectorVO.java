package com.cat.simple.system.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 人员选择器轻量视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "人员选择器视图对象")
public class UserSelectorVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "用户 ID")
    private Integer id;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "用户昵称")
    private String nickname;

    @Schema(description = "所属机构 ID 列表")
    private List<Integer> orgIds;

    @Schema(description = "所属机构完整路径名称列表")
    private List<String> orgNames;

    @Schema(description = "是否已删除（兜底回显标记）")
    private Boolean deleted;

}
