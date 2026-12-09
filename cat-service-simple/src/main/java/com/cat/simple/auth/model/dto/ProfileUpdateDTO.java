package com.cat.simple.auth.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 更新当前用户个人资料参数
 */
@Data
@Schema(description = "更新个人资料参数")
public class ProfileUpdateDTO {

    @Schema(description = "登录账号（可选，修改后会校验格式和唯一性并使旧令牌失效）")
    private String username;

    @Schema(description = "用户昵称")
    private String nickname;

    @Schema(description = "性别")
    private String sex;

    @Schema(description = "手机号")
    private Long phone;

}
