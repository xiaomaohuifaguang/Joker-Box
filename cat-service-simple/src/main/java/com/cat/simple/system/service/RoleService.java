package com.cat.simple.system.service;

import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.simple.system.model.dto.RoleQueryDTO;
import com.cat.simple.system.model.dto.RoleSaveDTO;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.RoleVO;

import java.util.List;

/**
 * 角色管理服务接口
 */
public interface RoleService {

    /**
     * 查询拥有指定服务与接口路径访问权限的角色列表
     */
    List<RoleDO> getRoleByPath(String server, String path);

    /**
     * 校验给定角色集合是否允许访问指定接口（超管角色与动态白名单直接放行；基于 Hash 缓存裁决，未登记路径不入缓存直接拒绝）
     */
    boolean allow(List<Integer> roleIds, String server, String path);

    /**
     * 分页查询角色列表
     */
    PageResult<RoleVO> queryPage(RoleQueryDTO query);

    /**
     * 安全删除角色（禁止删除系统内置角色；若仍有关联用户或 API 则拒绝；事务提交后清理角色、菜单与接口鉴权缓存）
     */
    void delete(Integer roleId);

    /**
     * 强制销毁角色（禁止删除系统内置角色；同时清空全部用户/API/菜单关联关系，事务提交后清理相关缓存）
     */
    void destroy(Integer roleId);

    /**
     * 新增角色（校验名称唯一；传入 withRole 时复制来源角色的菜单与 API 权限，事务提交后清理相关缓存）
     */
    RoleVO add(String roleName, Integer withRole);

    /**
     * 构建「服务 → 分组 → API」权限树并标记指定角色的绑定状态（roleId 为 null 时全部未绑定）
     */
    List<ApiPathServerTreeVO> apiPathTree(Integer roleId);

    /**
     * 查询角色详情（不存在抛出业务异常）
     */
    RoleVO info(Integer roleId);

    /**
     * 保存角色基础信息及关联的 API/菜单权限（超管角色固定全量权限不覆写关联表；事务提交后清理相关缓存）
     */
    void save(RoleSaveDTO dto);

    /**
     * 查询角色下拉选项列表（基于全量角色缓存组装）
     */
    List<SelectOption> selector();

    /**
     * 按角色 ID 列表从缓存组装角色视图列表（供高频接口复用）
     */
    List<RoleVO> listByIds(List<Integer> roleIds);

}
