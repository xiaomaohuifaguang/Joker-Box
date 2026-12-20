package com.cat.simple.log.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * Web 请求审计日志表数据对象（严格对应 cat_web_log 表字段）
 */
@Data
@TableName("cat_web_log")
public class WebLogDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 请求路径（ServletPath）
     */
    private String reqPath;

    /**
     * HTTP 方法（GET / POST 等）
     */
    private String reqMethod;

    /**
     * 请求参数（已脱敏、截断）
     */
    private String reqArgs;

    /**
     * 控制器类名
     */
    private String className;

    /**
     * 响应内容或异常信息（已脱敏、截断）
     */
    private String repArgs;

    /**
     * 控制器方法名
     */
    private String methodName;

    /**
     * 客户端 IP
     */
    private String remoteAddr;

    /**
     * 请求开始时间
     */
    private LocalDateTime createTime;

    /**
     * 请求结束时间
     */
    private LocalDateTime endTime;

    /**
     * 响应耗时（毫秒）
     */
    private long resTime;

    /**
     * 操作用户 ID（对应表 varchar 字段）
     */
    private String userId;

    /**
     * 链路追踪 ID（对应响应头 X-Trace-Id）
     */
    private String traceId;

}
