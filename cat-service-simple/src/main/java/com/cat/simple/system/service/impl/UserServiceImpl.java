package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.constant.UserConstants;
import com.cat.simple.system.mapper.OrgMapper;
import com.cat.simple.system.mapper.RoleMapper;
import com.cat.simple.system.mapper.UserExtendMapper;
import com.cat.simple.system.mapper.UserMapper;
import com.cat.simple.system.model.convert.RoleConvert;
import com.cat.simple.system.model.convert.UserConvert;
import com.cat.simple.system.model.dto.UserQueryDTO;
import com.cat.simple.system.model.dto.UserScopeSelectorDTO;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.model.entity.UserExtendDO;
import com.cat.simple.system.model.entity.UserOrgPair;
import com.cat.simple.system.model.entity.UserRolePair;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.model.vo.UserExtendVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.model.vo.UserVO;
import com.cat.simple.system.service.OrgService;
import com.cat.simple.system.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 用户管理服务实现
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserMapper userMapper;
    private final UserExtendMapper userExtendMapper;
    private final RoleMapper roleMapper;
    private final OrgMapper orgMapper;
    private final OrgService orgService;
    private final PasswordEncoder passwordEncoder;
    private final CacheService cacheService;

    @Override
    public PageResult<UserVO> queryPage(UserQueryDTO query) {
        UserQueryDTO param = query == null ? new UserQueryDTO() : query;
        IPage<UserVO> mpPage = userMapper.selectUserPage(PageUtils.toPage(param), param);
        PageResult<UserVO> pageResult = PageUtils.toPageResult(mpPage);
        fillUserExtends(pageResult.getRecords());
        return pageResult;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer userId) {
        requireUser(userId);
        if (UserConstants.SUPER_ADMIN_USER_ID.equals(userId)) {
            throw new BaseBusinessException("超级管理员账号不允许删除");
        }
        List<RoleDO> roles = roleMapper.getRolesByUserId(userId);
        boolean isAdmin = roles.stream().anyMatch(r -> RoleConstants.ROLE_ADMIN_ID.equals(r.getId()));
        if (isAdmin) {
            throw new BaseBusinessException("该用户拥有管理员角色，不允许删除");
        }
        userMapper.deleteRolesByUserId(userId);
        userMapper.deleteOrgsByUserId(userId);
        userMapper.deleteById(userId);
        TransactionUtils.afterCommit(() -> {
            cacheService.delete(UserConstants.LOGIN_USER, userId);
            cacheService.delete(UserConstants.USER_TOKENS, userId);
            cacheService.delete(UserConstants.USER_EXTEND, userId);
        });
    }

    @Override
    public UserVO getUserInfo(Integer userId) {
        UserDO user = requireUser(userId);
        UserVO vo = UserConvert.INSTANCE.toVO(user);
        UserExtendDO extend = userExtendMapper.selectById(userId);
        vo.setUserExtend(extend == null ? new UserExtendVO() : UserConvert.INSTANCE.toExtendVO(extend));
        return vo;
    }

    @Override
    public List<RoleVO> getRolesByUserId(Integer userId) {
        List<RoleDO> roles = roleMapper.getRolesByUserId(userId);
        return RoleConvert.INSTANCE.toVOList(roles);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addRole(Integer userId, Integer roleId) {
        requireUser(userId);
        if (roleMapper.selectById(roleId) == null) {
            throw new BaseBusinessException("角色不存在");
        }
        List<RoleDO> existingRoles = roleMapper.getRolesByUserId(userId);
        boolean alreadyBound = existingRoles.stream().anyMatch(r -> Objects.equals(r.getId(), roleId));
        if (alreadyBound) {
            throw new BaseBusinessException("角色已绑定，无需重复绑定");
        }
        userMapper.insertUserAndRole(userId, roleId, LocalDateTime.now());
        evictUserCacheAfterCommit(userId, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRole(Integer userId, Integer roleId) {
        requireUser(userId);
        if (UserConstants.SUPER_ADMIN_USER_ID.equals(userId) && RoleConstants.ROLE_ADMIN_ID.equals(roleId)) {
            throw new BaseBusinessException("超级管理员角色不允许撤销");
        }
        if (RoleConstants.ROLE_DEFAULT_ID.equals(roleId)) {
            throw new BaseBusinessException("默认角色不允许解绑");
        }
        userMapper.removeUserAndRole(userId, roleId);
        evictUserCacheAfterCommit(userId, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Integer userId) {
        UserDO user = requireUser(userId);
        user.setPassword(passwordEncoder.encode(UserConstants.DEFAULT_PASSWORD));
        userMapper.updateById(user);
        evictUserCacheAfterCommit(userId, true);
    }

    @Override
    public List<OrgVO> getOrgsByUserId(Integer userId) {
        return buildOrgsByIds(orgMapper.getOrgIdsByUserId(userId));
    }

    @Override
    public List<OrgVO> buildOrgsByIds(List<Integer> orgIds) {
        if (CollectionUtils.isEmpty(orgIds)) {
            return Collections.emptyList();
        }
        // 利用已缓存的机构树在内存中拼出完整路径，避免递归 SQL 和 N+1 查询
        Map<Integer, String> fullPathMap = buildOrgFullPathMap(orgService.getOrgTree());
        List<OrgVO> result = new ArrayList<>(orgIds.size());
        for (Integer orgId : orgIds) {
            if (OrgConstants.ROOT_PARENT_ID.equals(orgId)) {
                OrgVO rootVo = new OrgVO();
                rootVo.setId(OrgConstants.ROOT_PARENT_ID);
                rootVo.setName(OrgConstants.ROOT_ORG_NAME);
                result.add(rootVo);
            } else if (fullPathMap.containsKey(orgId)) {
                OrgVO vo = new OrgVO();
                vo.setId(orgId);
                vo.setName(fullPathMap.get(orgId));
                result.add(vo);
            }
        }
        return result;
    }

    @Override
    public UserExtendVO getUserExtendCached(Integer userId) {
        if (userId == null) {
            return null;
        }
        return cacheService.getOrLoad(
                UserConstants.USER_EXTEND.key(userId),
                UserExtendVO.class,
                UserConstants.USER_EXTEND.ttl(),
                () -> {
                    UserExtendDO extend = userExtendMapper.selectById(userId);
                    return extend == null ? null : UserConvert.INSTANCE.toExtendVO(extend);
                }
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addOrg(Integer userId, Integer orgId) {
        requireUser(userId);
        if (!OrgConstants.ROOT_PARENT_ID.equals(orgId) && orgMapper.selectById(orgId) == null) {
            throw new BaseBusinessException("机构不存在");
        }
        List<Integer> boundOrgIds = orgMapper.getOrgIdsByUserId(userId);
        if (boundOrgIds.contains(orgId)) {
            throw new BaseBusinessException("机构已绑定，无需重复绑定");
        }
        userMapper.insertUserAndOrg(userId, orgId, LocalDateTime.now());
        evictUserCacheAfterCommit(userId, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteOrg(Integer userId, Integer orgId) {
        requireUser(userId);
        userMapper.removeUserAndOrg(userId, orgId);
        evictUserCacheAfterCommit(userId, false);
    }

    @Override
    public List<UserSelectorVO> selectorUserWithInfo(String search) {
        var wrapper = Wrappers.<UserDO>lambdaQuery()
                .select(UserDO::getId, UserDO::getUsername, UserDO::getNickname);
        if (StringUtils.hasText(search)) {
            String keyword = search.trim();
            // 使用 and(...) 包裹 OR 条件，确保与 @TableLogic 的 deleted='0' 正确组合
            wrapper.and(w -> w.like(UserDO::getUsername, keyword).or().like(UserDO::getNickname, keyword));
        }
        wrapper.orderByAsc(UserDO::getId).last("LIMIT 10");
        List<UserDO> users = userMapper.selectList(wrapper);
        return UserConvert.INSTANCE.toSelectorVOList(users);
    }

    @Override
    public List<UserSelectorVO> selectorInitByIds(List<Integer> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        List<UserDO> users = userMapper.selectList(Wrappers.<UserDO>lambdaQuery()
                .select(UserDO::getId, UserDO::getUsername, UserDO::getNickname)
                .in(UserDO::getId, ids));
        List<UserSelectorVO> result = UserConvert.INSTANCE.toSelectorVOList(users);
        enrichSelectorOrgs(result);
        return result;
    }

    @Override
    public Map<Integer, String> getDisplayNamesByIds(Collection<Integer> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyMap();
        }
        List<Integer> uniqueIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (uniqueIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<UserDO> users = userMapper.selectList(Wrappers.<UserDO>lambdaQuery()
                .select(UserDO::getId, UserDO::getUsername, UserDO::getNickname)
                .in(UserDO::getId, uniqueIds));
        if (CollectionUtils.isEmpty(users)) {
            return Collections.emptyMap();
        }
        Map<Integer, String> map = new HashMap<>(users.size());
        for (UserDO user : users) {
            if (user != null && user.getId() != null) {
                String displayName = StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
                if (StringUtils.hasText(displayName)) {
                    map.put(user.getId(), displayName);
                }
            }
        }
        return map;
    }

    @Override
    public List<UserSelectorVO> selectorByScope(UserScopeSelectorDTO dto) {
        UserScopeSelectorDTO param = dto == null ? new UserScopeSelectorDTO() : dto;
        boolean includeSubOrg = !Boolean.FALSE.equals(param.getIncludeSubOrg());

        List<Integer> effectiveOrgIds = null;
        if (Boolean.TRUE.equals(param.getCurrentUserOrgOnly())) {
            LoginUser loginUser = SecurityUtils.getLoginUser();
            List<Integer> selfOrgs = loginUser == null || CollectionUtils.isEmpty(loginUser.getOrgIds())
                    ? Collections.emptyList()
                    : loginUser.getOrgIds().stream()
                            .filter(id -> id != null && !OrgConstants.ROOT_PARENT_ID.equals(id))
                            .distinct()
                            .toList();
            if (selfOrgs.isEmpty()) {
                return Collections.emptyList();
            }
            List<Integer> expandedSelf = includeSubOrg ? orgService.listSubTreeOrgIds(selfOrgs) : selfOrgs;
            if (!CollectionUtils.isEmpty(param.getOrgIds())) {
                List<Integer> reqOrgs = cleanOrgIds(param.getOrgIds());
                if (!reqOrgs.isEmpty()) {
                    List<Integer> expandedReq = includeSubOrg ? orgService.listSubTreeOrgIds(reqOrgs) : reqOrgs;
                    Set<Integer> selfSet = new LinkedHashSet<>(expandedSelf);
                    effectiveOrgIds = expandedReq.stream().filter(selfSet::contains).distinct().toList();
                    if (effectiveOrgIds.isEmpty()) {
                        return Collections.emptyList();
                    }
                } else {
                    effectiveOrgIds = expandedSelf;
                }
            } else {
                effectiveOrgIds = expandedSelf;
            }
        } else if (!CollectionUtils.isEmpty(param.getOrgIds())) {
            List<Integer> cleaned = cleanOrgIds(param.getOrgIds());
            if (!cleaned.isEmpty()) {
                effectiveOrgIds = includeSubOrg ? orgService.listSubTreeOrgIds(cleaned) : cleaned;
            }
        }

        List<Integer> roleIds = CollectionUtils.isEmpty(param.getRoleIds())
                ? null
                : param.getRoleIds().stream().filter(Objects::nonNull).distinct().toList();
        if (roleIds != null && roleIds.isEmpty()) {
            roleIds = null;
        }

        String keyword = StringUtils.hasText(param.getSearch()) ? param.getSearch().trim() : null;
        int limit = param.getLimit() == null ? 50 : Math.min(Math.max(param.getLimit(), 1), 200);

        List<UserSelectorVO> users = userMapper.selectUsersByScope(effectiveOrgIds, roleIds, keyword, limit);
        enrichSelectorOrgs(users);
        return users;
    }

    @Override
    public List<UserSelectorVO> listUsersByRoleIds(List<Integer> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            return Collections.emptyList();
        }
        return userMapper.selectUsersByRoleIds(roleIds);
    }

    @Override
    public List<UserSelectorVO> listUsersByOrgIds(List<Integer> orgIds) {
        if (CollectionUtils.isEmpty(orgIds)) {
            return Collections.emptyList();
        }
        return userMapper.selectUsersByOrgIds(orgIds);
    }

    @Override
    public Map<Integer, List<Integer>> mapActiveUserIdsByRoleIds(Collection<Integer> roleIds) {
        return groupActiveUserPairs(roleIds, userMapper::selectActiveRoleUserPairs,
                UserRolePair::getRoleId, UserRolePair::getUserId);
    }

    @Override
    public Map<Integer, List<Integer>> mapActiveUserIdsByOrgIds(Collection<Integer> orgIds) {
        return groupActiveUserPairs(orgIds, userMapper::selectActiveOrgUserPairs,
                UserOrgPair::getOrgId, UserOrgPair::getUserId);
    }

    private static <T> Map<Integer, List<Integer>> groupActiveUserPairs(Collection<Integer> keys,
                                                                        Function<List<Integer>, List<T>> loader,
                                                                        Function<T, Integer> keyGetter,
                                                                        Function<T, Integer> userIdGetter) {
        if (CollectionUtils.isEmpty(keys)) {
            return Collections.emptyMap();
        }
        List<Integer> uniqueKeys = keys.stream().filter(Objects::nonNull).distinct().toList();
        if (uniqueKeys.isEmpty()) {
            return Collections.emptyMap();
        }
        List<T> pairs = loader.apply(uniqueKeys);
        if (CollectionUtils.isEmpty(pairs)) {
            return Collections.emptyMap();
        }
        Map<Integer, LinkedHashSet<Integer>> grouped = new HashMap<>();
        for (T pair : pairs) {
            if (pair == null) {
                continue;
            }
            Integer key = keyGetter.apply(pair);
            Integer userId = userIdGetter.apply(pair);
            if (key != null && userId != null) {
                grouped.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(userId);
            }
        }
        Map<Integer, List<Integer>> result = new HashMap<>(grouped.size());
        grouped.forEach((k, v) -> result.put(k, new ArrayList<>(v)));
        return result;
    }

    @Override
    public UserDO getByUsername(String username) {
        if (!StringUtils.hasText(username)) {
            return null;
        }
        return userMapper.selectOne(Wrappers.<UserDO>lambdaQuery()
                .eq(UserDO::getUsername, username.trim()));
    }

    @Override
    public LoginUser buildLoginUser(UserDO user) {
        if (user == null) {
            return null;
        }
        Integer userId = user.getId();
        List<RoleDO> roles = roleMapper.getRolesByUserId(userId);
        List<Integer> roleIds = roles.stream()
                .map(RoleDO::getId)
                .toList();
        boolean isAdmin = UserConstants.SUPER_ADMIN_USER_ID.equals(userId)
                || roles.stream().anyMatch(
                        r -> RoleConstants.ROLE_ADMIN_ID.equals(r.getId()) || "1".equals(r.getAdmin()));
        List<Integer> orgIds = orgMapper.getOrgIdsByUserId(userId);

        return new LoginUser()
                .setUserId(userId)
                .setUsername(user.getUsername())
                .setNickname(user.getNickname())
                .setRoleIds(roleIds)
                .setOrgIds(orgIds)
                .setAdmin(isAdmin);
    }

    /* ========== 内部辅助方法 ========== */

    private UserDO requireUser(Integer userId) {
        UserDO user = userMapper.selectById(userId);
        if (user == null) {
            throw new BaseBusinessException("用户不存在");
        }
        return user;
    }

    private void fillUserExtends(List<UserVO> records) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<Integer> userIds = records.stream()
                .map(UserVO::getId)
                .filter(Objects::nonNull)
                .toList();
        if (userIds.isEmpty()) {
            return;
        }
        Map<Integer, UserExtendDO> extendMap = userExtendMapper.selectByIds(userIds).stream()
                .collect(Collectors.toMap(UserExtendDO::getUserId, Function.identity(), (a, b) -> a));
        for (UserVO vo : records) {
            UserExtendDO extend = extendMap.get(vo.getId());
            if (extend != null) {
                vo.setUserExtend(UserConvert.INSTANCE.toExtendVO(extend));
            }
        }
    }

    private List<Integer> cleanOrgIds(List<Integer> orgIds) {
        if (CollectionUtils.isEmpty(orgIds)) {
            return Collections.emptyList();
        }
        List<Integer> filtered = orgIds.stream()
                .filter(id -> id != null && !OrgConstants.ROOT_PARENT_ID.equals(id))
                .distinct()
                .toList();
        // 若入参包含虚拟根 -1 且无其他具体机构，则视为全员不限制机构
        return filtered;
    }

    private void enrichSelectorOrgs(List<UserSelectorVO> users) {
        if (CollectionUtils.isEmpty(users)) {
            return;
        }
        List<Integer> userIds = users.stream()
                .map(UserSelectorVO::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (userIds.isEmpty()) {
            return;
        }
        List<UserOrgPair> pairs = userMapper.selectUserOrgPairs(userIds);
        Map<Integer, List<Integer>> userOrgMap = new HashMap<>();
        if (!CollectionUtils.isEmpty(pairs)) {
            for (UserOrgPair pair : pairs) {
                if (pair == null || pair.getUserId() == null || pair.getOrgId() == null
                        || OrgConstants.ROOT_PARENT_ID.equals(pair.getOrgId())) {
                    continue;
                }
                userOrgMap.computeIfAbsent(pair.getUserId(), k -> new ArrayList<>()).add(pair.getOrgId());
            }
        }
        Map<Integer, String> fullPathMap = userOrgMap.isEmpty()
                ? Collections.emptyMap()
                : buildOrgFullPathMap(orgService.getOrgTree());
        for (UserSelectorVO vo : users) {
            List<Integer> boundOrgs = userOrgMap.getOrDefault(vo.getId(), Collections.emptyList());
            List<Integer> validOrgIds = new ArrayList<>(boundOrgs.size());
            List<String> validOrgNames = new ArrayList<>(boundOrgs.size());
            for (Integer orgId : boundOrgs) {
                if (fullPathMap.isEmpty() || fullPathMap.containsKey(orgId)) {
                    validOrgIds.add(orgId);
                    if (fullPathMap.containsKey(orgId)) {
                        validOrgNames.add(fullPathMap.get(orgId));
                    }
                }
            }
            vo.setOrgIds(validOrgIds);
            vo.setOrgNames(validOrgNames);
            vo.setDeleted(Boolean.FALSE);
        }
    }

    private Map<Integer, String> buildOrgFullPathMap(OrgTreeVO root) {
        Map<Integer, String> pathMap = new HashMap<>();
        if (root == null || CollectionUtils.isEmpty(root.getChildren())) {
            return pathMap;
        }
        for (OrgTreeVO topOrg : root.getChildren()) {
            walkOrgPath(topOrg, "", pathMap);
        }
        return pathMap;
    }

    private void walkOrgPath(OrgTreeVO node, String prefix, Map<Integer, String> pathMap) {
        if (node == null || node.getId() == null) {
            return;
        }
        String currentPath = StringUtils.hasText(prefix) ? prefix + "/" + node.getName() : node.getName();
        pathMap.put(node.getId(), currentPath);
        if (!CollectionUtils.isEmpty(node.getChildren())) {
            for (OrgTreeVO child : node.getChildren()) {
                walkOrgPath(child, currentPath, pathMap);
            }
        }
    }

    private void evictUserCacheAfterCommit(Integer userId, boolean evictTokens) {
        if (userId == null) {
            return;
        }
        TransactionUtils.afterCommit(() -> {
            cacheService.delete(UserConstants.LOGIN_USER, userId);
            if (evictTokens) {
                cacheService.delete(UserConstants.USER_TOKENS, userId);
            }
        });
    }

}
