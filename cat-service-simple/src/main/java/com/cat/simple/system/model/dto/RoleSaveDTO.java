package com.cat.simple.system.model.dto;

import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 保存角色及关联 API / 权限节点入参
 */
@Data
@Schema(description = "保存角色及权限入参")
public class RoleSaveDTO {

    @Schema(description = "角色信息", requiredMode = Schema.RequiredMode.REQUIRED)
    @Valid
    @NotNull(message = "角色信息不能为空")
    private RoleUpdateDTO role;

    @Schema(description = "API 路径关系树")
    private List<ApiPathServerTreeVO> apiPathTree;

    @Schema(description = "关联权限节点 ID 集合（全端合并提交，后端自动补齐 ROLE 祖先链）")
    private List<Integer> permissionIds;

}
