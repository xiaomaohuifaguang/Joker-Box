package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 用户扩展信息视图对象
 */
@Data
@Schema(description = "用户扩展信息")
public class UserExtendVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "用户 ID")
    private Integer userId;

    @Schema(description = "性别")
    private String sex;

    @Schema(description = "邮箱")
    private String mail;

    @Schema(description = "手机号")
    private Long phone;

}
