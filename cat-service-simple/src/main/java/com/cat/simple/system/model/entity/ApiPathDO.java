package com.cat.simple.system.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 接口路径表数据对象（严格对应 cat_api_path 表，联合键 server + path）
 */
@Data
@TableName("cat_api_path")
public class ApiPathDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * API 路径
     */
    private String path;

    /**
     * 服务名称
     */
    private String server;

    /**
     * 是否白名单（1-是，0-否）
     */
    private String whiteList;

    /**
     * 接口名称
     */
    private String name;

    /**
     * 分组名称
     */
    private String groupName;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}
