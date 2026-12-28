package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.system.constant.PermissionConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.enums.AccessModeEnum;
import com.cat.simple.system.enums.PermissionScopeEnum;
import com.cat.simple.system.enums.PermissionTypeEnum;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.mapper.PermissionMapper;
import com.cat.simple.system.mapper.RoleMapper;
import com.cat.simple.system.model.convert.RoleConvert;
import com.cat.simple.system.model.dto.RoleQueryDTO;
import com.cat.simple.system.model.dto.RoleSaveDTO;
import com.cat.simple.system.model.dto.RoleUpdateDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.entity.PermissionDO;
import com.cat.simple.system.model.entity.RoleDO;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 角色管理服务实现
 */
@Service
@RequiredArgsConstructor
public class RoleServiceImpl implements RoleService {

    private final RoleMapper roleMapper;
    private final ApiPathMapper apiPathMapper;
    private final PermissionMapper permissionMapper;
    private final CacheService cacheService;

    @Override
    public boolean allow(LoginUser loginUser, String server, String path) {
        if (PermissionConstants.isSuperAdmin(loginUser)) {
            return true;
        }
        return checkPermission(loginUser, loginUser == null ? null : loginUser.getRoleIds(), server, path);
    }

    @Override
    public boolean allow(List<Integer> roleIds, String server, String path) {
        if (!CollectionUtils.isEmpty(roleIds) && roleIds.contains(RoleConstants.ROLE_ADMIN_ID)) {
            return true;
        }
        return checkPermission(null, roleIds, server, path);
    }

    @Override
    public PageResult<RoleVO> queryPage(RoleQueryDTO query) {
        RoleQueryDTO param = query == null ? new RoleQueryDTO() : query;
        IPage<RoleVO> mpPage = roleMapper.selectRolePage(PageUtils.toPage(param), param);
        if (mpPage != null && !CollectionUtils.isEmpty(mpPage.getRecords())) {
            mpPage.getRecords().forEach(RoleConvert.INSTANCE::fillProtectionFlags);
        }
        return PageUtils.toPageResult(mpPage);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer roleId) {
        validateDeletableRole(roleId);
        if (roleMapper.selectById(roleId) == null) {
            throw new BaseBusinessException("角色不存在");
        }
        if (roleMapper.countActiveUsersByRoleId(roleId) > 0) {
            throw new BaseBusinessException("角色仍有关联用户，请先解除关联");
        }
        if (roleMapper.countApiByRoleId(roleId) > 0) {
            throw new BaseBusinessException("角色仍有关联API，请先解除关联");
        }
        roleMapper.deleteRolePermissionRelation(roleId);
        roleMapper.deleteById(roleId);
        evictRoleCacheAfterCommit(roleId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void destroy(Integer roleId) {
        validateDeletableRole(roleId);
        if (roleMapper.selectById(roleId) == null) {
            throw new BaseBusinessException("角色不存在");
        }
        roleMapper.deleteUserRoleByRoleId(roleId);
        roleMapper.deleteRoleApiRelation(roleId);
        roleMapper.deleteRolePermissionRelation(roleId);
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

        if (withRole != null && roleMapper.selectById(withRole) != null) {
            LocalDateTime now = LocalDateTime.now();
            List<Integer> copiedPermIds = resolveCopiedPermissionIds(withRole);
            if (!copiedPermIds.isEmpty()) {
                roleMapper.insertRolePermissionRelation(entity.getId(), copiedPermIds, now);
            }
            List<ApiPathDO> sourceApis = apiPathMapper.selectAllByRoleId(withRole);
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
            TransactionUtils.afterCommit(() -> cacheService.delete(RoleConstants.ALL_ROLES));
        }
        return RoleConvert.INSTANCE.toVO(entity);
    }

    @Override
    public List<ApiPathServerTreeVO> apiPathTree(Integer roleId) {
        return ApiPathServiceImpl.buildApiPathTree(
                apiPathMapper,
                (server, groupName) -> apiPathMapper.selectListByRoleId(roleId, server, groupName));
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

        // permissionReadonly（roleId=1）：仅允许改名，静默忽略 admin / apiPathTree / permissionIds 覆写
        if (RoleConstants.ROLE_ADMIN_ID.equals(existing.getId())) {
            if (needUpdate) {
                roleMapper.updateById(existing);
                TransactionUtils.afterCommit(() -> cacheService.delete(RoleConstants.ALL_ROLES));
            }
            return;
        }

        if (StringUtils.hasText(roleDto.getAdmin()) && !Objects.equals(existing.getAdmin(), roleDto.getAdmin())) {
            existing.setAdmin(roleDto.getAdmin());
        }

        LocalDateTime now = LocalDateTime.now();
        List<Map<String, String>> apiRelations = ApiPathServiceImpl.extractApiRelations(dto.getApiPathTree());
        roleMapper.deleteRoleApiRelation(existing.getId());
        if (!apiRelations.isEmpty()) {
            roleMapper.insertRoleApiRelation(existing.getId(), apiRelations, now);
        }

        List<Integer> completedPermIds = filterAndCompleteRoleAncestors(dto.getPermissionIds());
        roleMapper.deleteRolePermissionRelation(existing.getId());
        if (!completedPermIds.isEmpty()) {
            roleMapper.insertRolePermissionRelation(existing.getId(), completedPermIds, now);
        }

        roleMapper.updateById(existing);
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

    /* ========== 内部辅助方法 ========== */

    private boolean checkPermission(LoginUser loginUser, List<Integer> roleIds, String server, String path) {
        if (!StringUtils.hasText(server) || !StringUtils.hasText(path)) {
            return false;
        }
        ApiPathPermissionCache permission = getOrLoadPathPermission(server, path);
        if (permission == null) {
            return false;
        }
        if (permission.isPublicAccess()) {
            return true;
        }
        if (loginUser != null && (permission.isLoginAccess() || (permission.isAdminLoginAccess() && loginUser.isAdmin()))) {
            return true;
        }
        if (CollectionUtils.isEmpty(roleIds) || CollectionUtils.isEmpty(permission.getAllowedRoleIds())) {
            return false;
        }
        return roleIds.stream().anyMatch(permission.getAllowedRoleIds()::contains);
    }

    private List<Integer> resolveCopiedPermissionIds(Integer sourceRoleId) {
        List<PermissionDO> allPermissions = permissionMapper.selectAllOrdered();
        if (CollectionUtils.isEmpty(allPermissions)) {
            return Collections.emptyList();
        }
        if (RoleConstants.ROLE_ADMIN_ID.equals(sourceRoleId)) {
            Set<Integer> effectiveEnabledIds = PermissionServiceImpl.computeEffectiveEnabledIds(allPermissions);
            return allPermissions.stream()
                    .filter(p -> effectiveEnabledIds.contains(p.getId()))
                    .filter(p -> AccessModeEnum.ROLE.getCode().equals(p.getAccessMode()))
                    .map(PermissionDO::getId)
                    .distinct()
                    .toList();
        }
        return filterAndCompleteRoleAncestors(permissionMapper.selectPermissionIdsByRoleId(sourceRoleId), allPermissions);
    }

    /**
     * 仅保留数据库存在且 access_mode = ROLE 的节点，并自动补齐其沿 parentId 到根的 ROLE 祖先链
     */
    private List<Integer> filterAndCompleteRoleAncestors(List<Integer> rawPermissionIds) {
        if (CollectionUtils.isEmpty(rawPermissionIds)) {
            return Collections.emptyList();
        }
        return filterAndCompleteRoleAncestors(rawPermissionIds, permissionMapper.selectAllOrdered());
    }

    private List<Integer> filterAndCompleteRoleAncestors(List<Integer> rawPermissionIds, List<PermissionDO> allPermissions) {
        if (CollectionUtils.isEmpty(rawPermissionIds) || CollectionUtils.isEmpty(allPermissions)) {
            return Collections.emptyList();
        }
        Map<Integer, PermissionDO> nodeMap = allPermissions.stream()
                .filter(p -> p.getId() != null)
                .collect(Collectors.toMap(PermissionDO::getId, Function.identity(), (a, b) -> a));

        Set<Integer> result = new LinkedHashSet<>();
        for (Integer rawId : rawPermissionIds) {
            if (rawId == null) {
                continue;
            }
            PermissionDO node = nodeMap.get(rawId);
            if (node == null || !AccessModeEnum.ROLE.getCode().equals(node.getAccessMode())) {
                continue;
            }
            result.add(node.getId());
            Integer cursor = node.getParentId() == null ? PermissionConstants.ROOT_PARENT_ID : node.getParentId();
            Set<Integer> visited = new HashSet<>();
            while (cursor > 0 && visited.add(cursor)) {
                PermissionDO ancestor = nodeMap.get(cursor);
                if (ancestor == null) {
                    break;
                }
                if (AccessModeEnum.ROLE.getCode().equals(ancestor.getAccessMode())) {
                    result.add(ancestor.getId());
                }
                cursor = ancestor.getParentId() == null ? PermissionConstants.ROOT_PARENT_ID : ancestor.getParentId();
            }
        }
        return new ArrayList<>(result);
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

        boolean publicAccess = "1".equals(apiPath.getWhiteList());
        boolean loginAccess = false;
        boolean adminLoginAccess = false;
        Set<Integer> allowedRoleIds = new HashSet<>();

        List<Integer> boundPermIds = permissionMapper.selectPermissionIdsByApiPath(server, path);
        List<Integer> activeRolePermIds = new ArrayList<>();
        if (!CollectionUtils.isEmpty(boundPermIds)) {
            List<PermissionDO> allPermissions = PermissionServiceImpl.loadAllCached(cacheService, permissionMapper);
            Set<Integer> effectiveEnabledIds = PermissionServiceImpl.computeEffectiveEnabledIds(allPermissions);
            Map<Integer, PermissionDO> nodeMap = allPermissions.stream()
                    .filter(p -> p.getId() != null)
                    .collect(Collectors.toMap(PermissionDO::getId, Function.identity(), (a, b) -> a));

            for (Integer permId : boundPermIds) {
                PermissionDO perm = effectiveEnabledIds.contains(permId) ? nodeMap.get(permId) : null;
                if (perm == null || PermissionTypeEnum.DIR.getCode().equals(perm.getType())) {
                    continue;
                }
                boolean isAdminScope = PermissionScopeEnum.ADMIN.getCode().equals(perm.getScope());
                String accessMode = perm.getAccessMode();
                if (AccessModeEnum.PUBLIC.getCode().equals(accessMode) && !isAdminScope) {
                    publicAccess = true;
                } else if (AccessModeEnum.LOGIN.getCode().equals(accessMode)) {
                    if (isAdminScope) {
                        adminLoginAccess = true;
                    } else {
                        loginAccess = true;
                    }
                } else if (AccessModeEnum.ROLE.getCode().equals(accessMode)) {
                    activeRolePermIds.add(permId);
                }
            }
        }

        if (!publicAccess) {
            List<Integer> directRoleIds = roleMapper.selectRoleIdsByDirectApiPath(server, path);
            if (!CollectionUtils.isEmpty(directRoleIds)) {
                allowedRoleIds.addAll(directRoleIds);
            }
            if (!activeRolePermIds.isEmpty()) {
                List<Integer> permRoleIds = roleMapper.selectRoleIdsByPermissionIds(activeRolePermIds);
                if (!CollectionUtils.isEmpty(permRoleIds)) {
                    allowedRoleIds.addAll(permRoleIds);
                }
            }
        }

        ApiPathPermissionCache loaded = new ApiPathPermissionCache(publicAccess, loginAccess, adminLoginAccess, allowedRoleIds);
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
                () -> RoleConvert.INSTANCE.toVOList(roleMapper.selectList(
                        Wrappers.<RoleDO>lambdaQuery().orderByAsc(RoleDO::getId)))
        );
        return cached == null ? Collections.emptyList() : cached;
    }

    private void evictRoleCacheAfterCommit(Integer roleId) {
        TransactionUtils.afterCommit(() -> {
            cacheService.delete(RoleConstants.ALL_ROLES);
            cacheService.hDelete(PermissionConstants.ROLE_PERMISSIONS.prefix(), String.valueOf(roleId));
            cacheService.delete(RoleConstants.API_PATH_AUTH);
        });
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApiPathPermissionCache implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private boolean publicAccess;
        private boolean loginAccess;
        private boolean adminLoginAccess;
        private Set<Integer> allowedRoleIds;
    }

}
