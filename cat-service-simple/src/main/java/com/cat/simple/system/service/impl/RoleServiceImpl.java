package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.simple.system.constant.MenuConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.mapper.MenuMapper;
import com.cat.simple.system.mapper.RoleMapper;
import com.cat.simple.system.model.convert.RoleConvert;
import com.cat.simple.system.model.dto.RoleQueryDTO;
import com.cat.simple.system.model.dto.RoleSaveDTO;
import com.cat.simple.system.model.dto.RoleUpdateDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.entity.MenuDO;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.vo.ApiPathBindVO;
import com.cat.simple.system.model.vo.ApiPathGroupVO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.service.RoleService;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 角色管理服务实现
 */
@Service
@RequiredArgsConstructor
public class RoleServiceImpl implements RoleService {

    private final RoleMapper roleMapper;
    private final ApiPathMapper apiPathMapper;
    private final MenuMapper menuMapper;
    private final CacheService cacheService;

    @Override
    public List<RoleDO> getRoleByPath(String server, String path) {
        return roleMapper.getRoleByPath(server, path);
    }

    @Override
    public boolean allow(List<Integer> roleIds, String server, String path) {
        if (!CollectionUtils.isEmpty(roleIds)
                && roleIds.contains(RoleConstants.ROLE_ADMIN_ID)) {
            return true;
        }
        if (!StringUtils.hasText(server) || !StringUtils.hasText(path)) {
            return false;
        }
        ApiPathPermissionCache permission = getOrLoadPathPermission(server, path);
        if (permission == null) {
            return false;
        }
        if (permission.isWhiteList()) {
            return true;
        }
        if (CollectionUtils.isEmpty(roleIds) || CollectionUtils.isEmpty(permission.getAllowedRoleIds())) {
            return false;
        }
        for (Integer roleId : roleIds) {
            if (permission.getAllowedRoleIds().contains(roleId)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public PageResult<RoleVO> queryPage(RoleQueryDTO query) {
        RoleQueryDTO param = query == null ? new RoleQueryDTO() : query;
        IPage<RoleVO> mpPage = roleMapper.selectRolePage(PageUtils.toPage(param), param);
        return PageUtils.toPageResult(mpPage);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer roleId) {
        validateDeletableRole(roleId);
        RoleDO existing = roleMapper.selectById(roleId);
        if (existing == null) {
            throw new BaseBusinessException("角色不存在");
        }
        if (roleMapper.countActiveUsersByRoleId(roleId) > 0) {
            throw new BaseBusinessException("角色仍有关联用户，请先解除关联");
        }
        if (roleMapper.countApiByRoleId(roleId) > 0) {
            throw new BaseBusinessException("角色仍有关联API，请先解除关联");
        }
        roleMapper.deleteRoleMenuRelation(roleId);
        roleMapper.deleteById(roleId);
        evictRoleCacheAfterCommit(roleId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void destroy(Integer roleId) {
        validateDeletableRole(roleId);
        RoleDO existing = roleMapper.selectById(roleId);
        if (existing == null) {
            throw new BaseBusinessException("角色不存在");
        }
        roleMapper.deleteUserRoleByRoleId(roleId);
        roleMapper.deleteRoleApiRelation(roleId);
        roleMapper.deleteRoleMenuRelation(roleId);
        roleMapper.deleteById(roleId);
        evictRoleCacheAfterCommit(roleId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RoleVO add(String roleName, Integer withRole) {
        if (!StringUtils.hasText(roleName)) {
            throw new BaseBusinessException("角色名称不能为空");
        }
        String trimmedName = roleName.trim();
        validateRoleNameUnique(trimmedName, null);

        RoleDO entity = new RoleDO();
        entity.setName(trimmedName);
        entity.setAdmin("0");
        roleMapper.insert(entity);

        if (withRole != null) {
            RoleDO sourceRole = roleMapper.selectById(withRole);
            if (sourceRole != null) {
                LocalDateTime now = LocalDateTime.now();
                boolean sourceIsAdmin = RoleConstants.ROLE_ADMIN_ID.equals(sourceRole.getId());
                List<Integer> menuIds = menuMapper.queryAllByAuth(Collections.singletonList(sourceRole.getId()), sourceIsAdmin)
                        .stream()
                        .map(MenuDO::getId)
                        .distinct()
                        .toList();
                if (!menuIds.isEmpty()) {
                    roleMapper.insertRoleMenuRelation(entity.getId(), menuIds, now);
                }

                List<ApiPathDO> sourceApis = apiPathMapper.selectAllByRoleId(sourceRole.getId());
                if (!CollectionUtils.isEmpty(sourceApis)) {
                    List<Map<String, String>> relations = sourceApis.stream()
                            .map(api -> {
                                Map<String, String> item = new HashMap<>(4);
                                item.put("server", api.getServer());
                                item.put("apiPath", api.getPath());
                                return item;
                            })
                            .toList();
                    roleMapper.insertRoleApiRelation(entity.getId(), relations, now);
                }
                evictRoleCacheAfterCommit(entity.getId());
            } else {
                evictAllRolesCacheAfterCommit();
            }
        } else {
            evictAllRolesCacheAfterCommit();
        }

        return RoleConvert.INSTANCE.toVO(entity);
    }

    @Override
    public List<ApiPathServerTreeVO> apiPathTree(Integer roleId) {
        List<String> servers = apiPathMapper.selectServers();
        List<ApiPathServerTreeVO> result = new ArrayList<>(servers.size());
        for (String server : servers) {
            List<String> groups = apiPathMapper.selectGroups(server);
            List<ApiPathGroupVO> groupVos = new ArrayList<>(groups.size());
            for (String groupName : groups) {
                List<ApiPathBindVO> apiPaths = apiPathMapper.selectListByRoleId(roleId, server, groupName);
                groupVos.add(new ApiPathGroupVO(groupName, apiPaths));
            }
            result.add(new ApiPathServerTreeVO(server, groupVos));
        }
        return result;
    }

    @Override
    public RoleVO info(Integer roleId) {
        RoleDO entity = roleMapper.selectById(roleId);
        if (entity == null) {
            throw new BaseBusinessException("角色不存在");
        }
        return RoleConvert.INSTANCE.toVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(RoleSaveDTO dto) {
        RoleUpdateDTO roleDto = dto.getRole();
        RoleDO existing = roleMapper.selectById(roleDto.getId());
        if (existing == null) {
            throw new BaseBusinessException("角色不存在");
        }

        boolean needUpdate = false;
        if (StringUtils.hasText(roleDto.getName())) {
            String trimmedName = roleDto.getName().trim();
            if (!Objects.equals(existing.getName(), trimmedName)) {
                validateRoleNameUnique(trimmedName, existing.getId());
                existing.setName(trimmedName);
                needUpdate = true;
            }
        }
        if (StringUtils.hasText(roleDto.getAdmin()) && !Objects.equals(existing.getAdmin(), roleDto.getAdmin())) {
            existing.setAdmin(roleDto.getAdmin());
            needUpdate = true;
        }
        if (needUpdate) {
            roleMapper.updateById(existing);
        }

        // 超级管理员角色固定拥有全量权限，不覆写关联表
        if (RoleConstants.ROLE_ADMIN_ID.equals(existing.getId())) {
            if (needUpdate) {
                evictAllRolesCacheAfterCommit();
            }
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        List<Map<String, String>> apiRelations = extractApiRelations(dto.getApiPathTree());
        roleMapper.deleteRoleApiRelation(existing.getId());
        if (!apiRelations.isEmpty()) {
            roleMapper.insertRoleApiRelation(existing.getId(), apiRelations, now);
        }

        roleMapper.deleteRoleMenuRelation(existing.getId());
        if (!CollectionUtils.isEmpty(dto.getMenuChoose())) {
            roleMapper.insertRoleMenuRelation(existing.getId(), dto.getMenuChoose(), now);
        }

        if (!needUpdate) {
            roleMapper.updateById(existing);
        }
        evictRoleCacheAfterCommit(existing.getId());
    }

    @Override
    public List<SelectOption> selector() {
        return getAllRolesCached().stream()
                .map(role -> new SelectOption(role.getId(), role.getName()))
                .toList();
    }

    @Override
    public List<RoleVO> listByIds(List<Integer> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            return Collections.emptyList();
        }
        Set<Integer> targetIds = new HashSet<>(roleIds);
        return getAllRolesCached().stream()
                .filter(role -> targetIds.contains(role.getId()))
                .toList();
    }

    private void validateDeletableRole(Integer roleId) {
        if (RoleConstants.ROLE_ADMIN_ID.equals(roleId) || RoleConstants.ROLE_DEFAULT_ID.equals(roleId)) {
            throw new BaseBusinessException("该角色为系统默认角色，不允许删除");
        }
    }

    private void validateRoleNameUnique(String roleName, Integer excludeId) {
        Long count = roleMapper.selectCount(Wrappers.<RoleDO>lambdaQuery()
                .eq(RoleDO::getName, roleName)
                .ne(excludeId != null, RoleDO::getId, excludeId));
        if (count != null && count > 0) {
            throw new BaseBusinessException("角色名称已存在");
        }
    }

    private List<Map<String, String>> extractApiRelations(List<ApiPathServerTreeVO> apiPathTree) {
        if (CollectionUtils.isEmpty(apiPathTree)) {
            return Collections.emptyList();
        }
        List<Map<String, String>> relations = new ArrayList<>();
        for (ApiPathServerTreeVO serverNode : apiPathTree) {
            if (serverNode == null || CollectionUtils.isEmpty(serverNode.getGroups())) {
                continue;
            }
            String server = serverNode.getServer();
            for (ApiPathGroupVO group : serverNode.getGroups()) {
                if (group == null || CollectionUtils.isEmpty(group.getApiPaths())) {
                    continue;
                }
                for (ApiPathBindVO apiPath : group.getApiPaths()) {
                    if (apiPath == null || !StringUtils.hasText(apiPath.getPath())
                            || Boolean.FALSE.equals(apiPath.getRoleBind())) {
                        continue;
                    }
                    Map<String, String> item = new HashMap<>(4);
                    item.put("server", server);
                    item.put("apiPath", apiPath.getPath());
                    relations.add(item);
                }
            }
        }
        return relations;
    }

    private ApiPathPermissionCache getOrLoadPathPermission(String server, String path) {
        String hashKey = RoleConstants.API_PATH_AUTH.prefix();
        String field = server + ":" + path;
        ApiPathPermissionCache cached = cacheService.hGet(hashKey, field, ApiPathPermissionCache.class);
        if (cached != null) {
            return cached;
        }

        ApiPathDO apiPath = apiPathMapper.selectOne(Wrappers.<ApiPathDO>lambdaQuery()
                .eq(ApiPathDO::getServer, server)
                .eq(ApiPathDO::getPath, path));
        // 未在 cat_api_path 注册的路径直接拒绝且不写入 Hash，防止随机 404 扫描撑爆缓存
        if (apiPath == null) {
            return null;
        }

        boolean whiteList = "1".equals(apiPath.getWhiteList());
        Set<Integer> allowedRoleIds = whiteList
                ? new HashSet<>()
                : getRoleByPath(server, path).stream()
                        .map(RoleDO::getId)
                        .collect(Collectors.toCollection(HashSet::new));

        ApiPathPermissionCache loaded = new ApiPathPermissionCache(whiteList, allowedRoleIds);
        cacheService.hSet(hashKey, field, loaded);
        Long ttl = cacheService.getExpire(hashKey);
        if (ttl != null && ttl == -1L) {
            cacheService.expire(hashKey, RoleConstants.API_PATH_AUTH.ttl());
        }
        return loaded;
    }

    private List<RoleVO> getAllRolesCached() {
        List<RoleVO> cached = cacheService.getListOrLoad(
                RoleConstants.ALL_ROLES,
                RoleVO.class,
                () -> {
                    List<RoleDO> roles = roleMapper.selectList(Wrappers.<RoleDO>lambdaQuery()
                            .orderByAsc(RoleDO::getId));
                    return RoleConvert.INSTANCE.toVOList(roles);
                }
        );
        return cached == null ? Collections.emptyList() : cached;
    }

    private void evictAllRolesCacheAfterCommit() {
        TransactionUtils.afterCommit(() -> cacheService.delete(RoleConstants.ALL_ROLES));
    }

    private void evictRoleCacheAfterCommit(Integer roleId) {
        TransactionUtils.afterCommit(() -> {
            cacheService.delete(RoleConstants.ALL_ROLES);
            cacheService.hDelete(MenuConstants.ROLE_MENUS.prefix(), String.valueOf(roleId));
            cacheService.delete(RoleConstants.API_PATH_AUTH);
        });
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApiPathPermissionCache implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private boolean whiteList;
        private Set<Integer> allowedRoleIds;
    }

}
