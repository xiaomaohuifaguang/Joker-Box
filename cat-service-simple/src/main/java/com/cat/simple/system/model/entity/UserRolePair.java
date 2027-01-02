package com.cat.simple.system.model.entity;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 用户与角色绑定关系轻量查询模型（仅用于 Mapper 批量映射活跃用户 ID）
 */
@Data
public class UserRolePair implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Integer userId;

    private Integer roleId;

}
