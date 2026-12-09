package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * API 路径视图对象
 */
@Data
@Schema(description = "API 路径视图对象")
public class ApiPathVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "API 路径")
    private String path;

    @Schema(description = "服务名称")
    private String server;

    @Schema(description = "是否白名单（1-是，0-否）")
    private String whiteList;

    @Schema(description = "接口名称")
    private String name;

    @Schema(description = "分组名称")
    private String groupName;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "是否白名单文案")
    public String getWhiteListStr() {
        return "1".equals(whiteList) ? "是" : "否";
    }

}
