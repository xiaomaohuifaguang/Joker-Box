package com.cat.simple.log.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 审计日志分页查询入参
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "审计日志分页查询入参")
public class WebLogQueryDTO extends PageQuery {

    @Schema(description = "请求路径（模糊匹配）")
    private String reqPath;

    @Schema(description = "请求方法（GET / POST 等）")
    private String reqMethod;

    @Schema(description = "操作用户 ID")
    private String userId;

    @Schema(description = "链路追踪 ID（精确匹配）")
    private String traceId;

    @Schema(description = "开始时间（包含）")
    private LocalDateTime startTime;

    @Schema(description = "结束时间（包含）")
    private LocalDateTime endTime;

}
