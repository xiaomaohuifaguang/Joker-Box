package com.cat.simple.system.model.entity;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 用户与组织机构绑定关系轻量查询模型（仅用于 Mapper 批量回填）
 */
@Data
public class UserOrgPair implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Integer userId;

    private Integer orgId;

}
