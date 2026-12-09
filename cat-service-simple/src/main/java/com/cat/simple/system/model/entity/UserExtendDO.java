package com.cat.simple.system.model.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 用户扩展表数据对象（严格对应 cat_user_extend 表字段）
 */
@Data
@TableName("cat_user_extend")
public class UserExtendDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 关联用户 ID（与 cat_user.id 一一对应）
     */
    @TableId("user_id")
    private Integer userId;

    /**
     * 性别（男 / 女 / 未知）
     */
    private String sex;

    /**
     * 绑定邮箱
     */
    private String mail;

    /**
     * 手机号
     */
    private Long phone;

}
