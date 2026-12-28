package com.cat.simple.system.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 批量拖拽排序/改挂入参
 */
@Data
@Schema(description = "权限节点批量排序/改挂入参")
public class PermissionBatchSortDTO {

    @Schema(description = "待更新节点排序项列表（至少包含一项）", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "排序项不能为空")
    @Valid
    private List<PermissionSortItemDTO> items;

    /**
     * 单个权限节点排序目标
     */
    @Data
    @Schema(description = "权限节点排序项")
    public static class PermissionSortItemDTO {

        @Schema(description = "节点 ID", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "节点ID不能为空")
        private Integer id;

        @Schema(description = "目标父节点 ID（根节点为 0）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "目标父节点ID不能为空")
        private Integer parentId;

        @Schema(description = "目标排序值", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "排序值不能为空")
        private Integer sort;

    }

}
