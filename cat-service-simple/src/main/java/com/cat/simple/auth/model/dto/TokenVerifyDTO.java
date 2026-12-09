package com.cat.simple.auth.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 令牌校验参数
 */
@Data
@Schema(description = "令牌校验参数")
public class TokenVerifyDTO {

    @Schema(description = "待校验的 JWT 令牌（可带或不带 Bearer 前缀）", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "令牌不能为空")
    private String token;

}
