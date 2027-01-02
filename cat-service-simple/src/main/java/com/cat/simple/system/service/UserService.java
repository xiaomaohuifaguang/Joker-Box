package com.cat.simple.system.service;

import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.system.model.dto.UserQueryDTO;
import com.cat.simple.system.model.dto.UserScopeSelectorDTO;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.model.vo.UserExtendVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.model.vo.UserVO;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 用户管理服务接口
 */
public interface UserService {

    /**
     * 分页查询用户列表并批量回填用户扩展信息（入参为 null 时使用默认分页参数）
     */
    PageResult<UserVO> queryPage(UserQueryDTO query);

    /**
     * 删除用户（禁止删除超管账号与持有管理员角色的用户；级联解除角色/机构绑定，事务提交后清理登录态、在线令牌与扩展信息缓存）
     */
    void delete(Integer userId);

    /**
     * 查询用户详情与扩展信息（扩展记录缺失时返回空对象，用户不存在抛出业务异常）
     */
    UserVO getUserInfo(Integer userId);

    /**
     * 查询用户已绑定的角色列表
     */
    List<RoleVO> getRolesByUserId(Integer userId);

    /**
     * 为用户绑定角色（校验用户/角色存在与防重；事务提交后仅清理登录态缓存，不踢下线令牌）
     */
    void addRole(Integer userId, Integer roleId);

    /**
     * 解绑用户角色（禁止撤销超管账号的超管角色与默认角色；事务提交后仅清理登录态缓存）
     */
    void deleteRole(Integer userId, Integer roleId);

    /**
     * 重置用户密码为系统默认密码（事务提交后清理登录态与在线令牌缓存，强制重新登录）
     */
    void resetPassword(Integer userId);

    /**
     * 查询用户已绑定的组织机构列表（含拼接后的完整机构路径）
     */
    List<OrgVO> getOrgsByUserId(Integer userId);

    /**
     * 为用户绑定组织机构（支持虚拟根机构 -1；防重复绑定，事务提交后仅清理登录态缓存）
     */
    void addOrg(Integer userId, Integer orgId);

    /**
     * 解绑用户组织机构（事务提交后仅清理登录态缓存）
     */
    void deleteOrg(Integer userId, Integer orgId);

    /**
     * 人员选择器模糊搜索（最多返回 10 条；search 为空或空白时返回默认前 10 条）
     */
    List<UserSelectorVO> selectorUserWithInfo(String search);

    /**
     * 人员选择器按 ID 集合回显（ids 为空时直接返回空列表，附带所属机构 ID 与名称路径）
     */
    List<UserSelectorVO> selectorInitByIds(List<Integer> ids);

    /**
     * 轻量批量查询用户展示名（userId -> nickname 优先、无昵称兜底 username；仅查主表，不查机构与 Redis）
     */
    Map<Integer, String> getDisplayNamesByIds(Collection<Integer> ids);

    /**
     * 按部门/角色/当前用户部门/关键字范围筛选人员（返回活跃用户，默认最多 50 条、上限 200 条）
     */
    List<UserSelectorVO> selectorByScope(UserScopeSelectorDTO dto);

    /**
     * 按角色 ID 集合批量查询未删除用户（内部跨域协作边界，roleIds 为空时返回空列表）
     */
    List<UserSelectorVO> listUsersByRoleIds(List<Integer> roleIds);

    /**
     * 按机构 ID 集合批量查询未删除用户（内部跨域协作边界，orgIds 为空时返回空列表）
     */
    List<UserSelectorVO> listUsersByOrgIds(List<Integer> orgIds);

    /**
     * 按角色 ID 集合批量映射未删除活跃用户 ID（roleId -> 按 userId 升序去重的列表，无冗余机构/扩展信息查询）
     */
    Map<Integer, List<Integer>> mapActiveUserIdsByRoleIds(Collection<Integer> roleIds);

    /**
     * 按机构 ID 集合批量映射未删除活跃用户 ID（orgId -> 按 userId 升序去重的列表，无冗余机构/扩展信息查询）
     */
    Map<Integer, List<Integer>> mapActiveUserIdsByOrgIds(Collection<Integer> orgIds);

    /**
     * 按用户名查询用户实体（内部/auth 模块使用）
     */
    UserDO getByUsername(String username);

    /**
     * 组装标准化 LoginUser（内部/auth 模块使用）
     */
    LoginUser buildLoginUser(UserDO user);

    /**
     * 按已知机构 ID 列表从机构树缓存拼装完整机构路径（0 SQL）
     */
    List<OrgVO> buildOrgsByIds(List<Integer> orgIds);

    /**
     * 从缓存查询用户扩展信息（0 SQL 热路径，未命中回源并短缓存空值）
     */
    UserExtendVO getUserExtendCached(Integer userId);

}
