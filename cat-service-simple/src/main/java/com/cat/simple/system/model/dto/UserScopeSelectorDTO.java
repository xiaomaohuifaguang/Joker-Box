package com.cat.simple.system.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 按范围筛选人员选择器请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "按范围筛选人员选择器请求参数")
public class UserScopeSelectorDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "限定部门 ID 列表")
    private List<Integer> orgIds;

    @Schema(description = "按部门筛选时是否包含下级子部门（默认 true）")
    private Boolean includeSubOrg = Boolean.TRUE;

    @Schema(description = "限定角色 ID 列表")
    private List<Integer> roleIds;

    @Schema(description = "是否仅限当前登录用户所属部门（默认 false）")
    private Boolean currentUserOrgOnly = Boolean.FALSE;

    @Schema(description = "关键字模糊搜索（用户名或昵称）")
    private String search;

    @Schema(description = "最大返回条数（默认 50，上限 200）")
    private Integer limit = 50;

}
