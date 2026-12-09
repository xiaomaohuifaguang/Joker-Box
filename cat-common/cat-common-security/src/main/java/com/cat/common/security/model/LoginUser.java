package com.cat.common.security.model;

import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 标准化当前登录用户信息（与具体数据库实体解耦，可用于单体或独立鉴权中心）
 */
@Data
@Accessors(chain = true)
public class LoginUser implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 用户 ID
     */
    private Integer userId;

    /**
     * 登录账号
     */
    private String username;

    /**
     * 用户昵称
     */
    private String nickname;

    /**
     * 角色 ID 列表
     */
    private List<Integer> roleIds = new ArrayList<>();

    /**
     * 所属组织机构 ID 列表
     */
    private List<Integer> orgIds = new ArrayList<>();

    /**
     * 是否拥有管理员权限
     */
    private boolean admin;

}
