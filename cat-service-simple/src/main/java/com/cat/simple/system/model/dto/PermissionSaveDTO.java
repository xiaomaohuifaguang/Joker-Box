package com.cat.simple.system.model.dto;

import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 保存权限节点及其关联 API 路径入参
 */
@Data
@Schema(description = "保存权限节点及关联API入参")
public class PermissionSaveDTO {

    @Schema(description = "权限节点信息", requiredMode = Schema.RequiredMode.REQUIRED)
    @Valid
    @NotNull(message = "权限节点信息不能为空")
    private PermissionUpdateDTO permission;

    @Schema(description = "关联的 API 路径关系树")
    private List<ApiPathServerTreeVO> apiPathTree;

}
