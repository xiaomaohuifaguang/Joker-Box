package com.cat.simple.auth.model.vo;

import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.model.vo.RoleVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 当前登录用户完整信息视图
 */
@Data
@Schema(description = "当前登录用户完整信息")
public class CurrentUserVO {

    @Schema(description = "用户 ID")
    private Integer userId;

    @Schema(description = "登录账号")
    private String username;

    @Schema(description = "用户昵称")
    private String nickname;

    @Schema(description = "是否管理员")
    private boolean admin;

    @Schema(description = "角色列表")
    private List<RoleVO> roles;

    @Schema(description = "所属机构列表")
    private List<OrgVO> orgs;

    @Schema(description = "性别")
    private String sex;

    @Schema(description = "邮箱")
    private String mail;

    @Schema(description = "手机号")
    private Long phone;

    @Schema(description = "已授权前端路由路径列表")
    private List<String> authPaths;

}
