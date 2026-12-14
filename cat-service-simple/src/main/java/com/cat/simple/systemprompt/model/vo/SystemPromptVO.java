package com.cat.simple.systemprompt.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 系统提示响应视图
 */
@Data
@Accessors(chain = true)
@Schema(description = "系统提示信息")
public class SystemPromptVO {

    @Schema(description = "系统提示 ID")
    private Integer id;

    @Schema(description = "系统提示消息")
    private String prompt;

    @Schema(description = "创建人 ID")
    private String createBy;

    @Schema(description = "创建人名称")
    private String createByName;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "截止生效时间")
    private LocalDateTime deadTime;

}
