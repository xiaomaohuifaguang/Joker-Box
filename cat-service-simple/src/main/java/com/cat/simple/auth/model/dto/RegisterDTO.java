package com.cat.simple.auth.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 用户注册入参
 */
@Data
@Schema(description = "用户注册入参")
public class RegisterDTO {

    @Schema(description = "登录账号（字母开头，4~20 位字母、数字或下划线）", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "用户名不能为空")
    private String username;

    @Schema(description = "登录密码（8~20 位可见字符）", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "密码不能为空")
    private String password;

    @Schema(description = "用户昵称（不传默认同用户名）")
    private String nickname;

    @Schema(description = "邮箱", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "邮箱不能为空")
    private String mail;

    @Schema(description = "邮箱验证码", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "验证码不能为空")
    private String code;

    @Schema(description = "性别（男/女/未知）")
    private String sex;

    @Schema(description = "手机号")
    private Long phone;

}
