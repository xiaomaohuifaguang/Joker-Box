package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 带绑定状态的 API 路径视图对象（供角色/菜单授权查询使用）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "带绑定状态的 API 路径视图对象")
public class ApiPathBindVO extends ApiPathVO {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "是否已绑定")
    private Boolean roleBind;

}
