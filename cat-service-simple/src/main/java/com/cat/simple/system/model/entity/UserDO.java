package com.cat.simple.system.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户表数据对象（严格对应 cat_user 表字段）
 */
@Data
@TableName("cat_user")
public class UserDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 用户类型（0-普通用户，预留扩展）
     */
    private String type;

    /**
     * 逻辑删除（0-正常，1-已删除）
     */
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private String deleted;

    /**
     * 登录账号
     */
    private String username;

    /**
     * 密码哈希（绝不通过 VO 暴露给前端）
     */
    private String password;

    /**
     * 用户昵称
     */
    private String nickname;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /**
     * 第三方客户端名称（兼容旧表字段）
     */
    private String clientName;

    /**
     * 第三方客户端 ID（兼容旧表字段）
     */
    private Integer clientId;

}
