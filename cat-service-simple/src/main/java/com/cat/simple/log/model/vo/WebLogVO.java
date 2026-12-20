package com.cat.simple.log.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * Web 请求审计日志视图对象
 */
@Data
@Schema(description = "Web 请求审计日志视图对象")
public class WebLogVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "日志 ID")
    private Integer id;

    @Schema(description = "请求路径")
    private String reqPath;

    @Schema(description = "HTTP 方法")
    private String reqMethod;

    @Schema(description = "请求参数（已脱敏）")
    private String reqArgs;

    @Schema(description = "控制器类名")
    private String className;

    @Schema(description = "响应内容或异常摘要（已脱敏）")
    private String repArgs;

    @Schema(description = "控制器方法名")
    private String methodName;

    @Schema(description = "客户端 IP")
    private String remoteAddr;

    @Schema(description = "请求开始时间")
    private LocalDateTime createTime;

    @Schema(description = "请求结束时间")
    private LocalDateTime endTime;

    @Schema(description = "响应耗时（毫秒）")
    private long resTime;

    @Schema(description = "操作用户 ID")
    private String userId;

    @Schema(description = "链路追踪 ID")
    private String traceId;

}
