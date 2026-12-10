package com.cat.simple.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 供 AI 工具调用返回的当前用户安全视图（严禁包含密码、令牌等敏感字段）
 */
@Data
@Accessors(chain = true)
@Schema(description = "AI 工具上下文用户信息视图")
public class AiToolUserInfoVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "用户昵称")
    private String nickname;

    @Schema(description = "是否管理员")
    private boolean admin;

    @Schema(description = "性别")
    private String sex = "未知";

    @Schema(description = "邮箱")
    private String mail;

    @Schema(description = "手机号")
    private String phone;

    @Schema(description = "已绑定角色名称列表")
    private List<String> roles;

    @Schema(description = "已绑定组织机构名称列表")
    private List<String> orgs;

}
