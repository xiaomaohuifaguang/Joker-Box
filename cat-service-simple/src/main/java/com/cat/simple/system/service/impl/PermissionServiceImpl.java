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
import com.cat.simple.system.constant.PermissionConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.enums.AccessModeEnum;
import com.cat.simple.system.enums.PermissionScopeEnum;
import com.cat.simple.system.enums.PermissionTypeEnum;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.mapper.PermissionMapper;
import com.cat.simple.system.model.convert.PermissionConvert;
import com.cat.simple.system.model.dto.PermissionBatchSortDTO;
import com.cat.simple.system.model.dto.PermissionCreateDTO;
import com.cat.simple.system.model.dto.PermissionQueryDTO;
import com.cat.simple.system.model.dto.PermissionSaveDTO;
import com.cat.simple.system.model.dto.PermissionUpdateDTO;
import com.cat.simple.system.model.entity.PermissionDO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.PermissionNavTreeVO;
import com.cat.simple.system.model.vo.PermissionRouteVO;
import com.cat.simple.system.model.vo.PermissionTreeVO;
import com.cat.simple.system.model.vo.PermissionVO;
import com.cat.simple.system.model.vo.RolePermissionChooseVO;
import com.cat.simple.system.model.vo.UserAccessVO;
import com.cat.simple.system.service.PermissionService;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 统一权限资源管理服务实现
 */
@Service
@RequiredArgsConstructor
public class PermissionServiceImpl implements PermissionService {

    private final PermissionMapper permissionMapper;
    private final ApiPathMapper apiPathMapper;
    private final CacheService cacheService;

    /**
     * 读取全量权限节点缓存（供同域 RoleServiceImpl 复用唯一数据源）
     */
    static List<PermissionDO> loadAllCached(CacheService cacheService, PermissionMapper permissionMapper) {
        List<PermissionDO> cached = cacheService.getListOrLoad(
                PermissionConstants.ALL_PERMISSIONS,
                PermissionDO.class,
                permissionMapper::selectAllOrdered
        );
        return cached == null ? Collections.emptyList() : cached;
    }

    /**
     * 基于全量权限列表自顶向下推导有效启用节点 ID 集合（自身及全部祖先均为启用状态）
     */
    static Set<Integer> computeEffectiveEnabledIds(List<PermissionDO> allPermissions) {
        if (allPermissions == null || allPermissions.isEmpty()) {
            return Collections.emptySet();
        }
        Map<Integer, List<PermissionDO>> childrenByParent = new HashMap<>();
        for (PermissionDO node : allPermissions) {
            if (node == null || node.getId() == null) {
                continue;
            }
            int parentId = node.getParentId() == null ? PermissionConstants.ROOT_PARENT_ID : node.getParentId();
            childrenByParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(node);
        }

        Set<Integer> effectiveIds = new HashSet<>();
        Deque<Integer> queue = new ArrayDeque<>();
        queue.add(PermissionConstants.ROOT_PARENT_ID);

        while (!queue.isEmpty()) {
            List<PermissionDO> children = childrenByParent.get(queue.poll());
            if (children == null || children.isEmpty()) {
                continue;
            }
            for (PermissionDO child : children) {
                if (PermissionConstants.STATUS_ENABLED.equals(child.getStatus()) && effectiveIds.add(child.getId())) {
                    queue.add(child.getId());
                }
            }
        }
        return effectiveIds;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(PermissionCreateDTO dto) {
        PermissionTypeEnum type = PermissionTypeEnum.require(dto.getType());
        AccessModeEnum accessMode = AccessModeEnum.requireOrDefault(dto.getAccessMode(), AccessModeEnum.ROLE);
        int parentId = dto.getParentId() == null ? PermissionConstants.ROOT_PARENT_ID : dto.getParentId();
        if (parentId < 0) {
            throw new BaseBusinessException("父节点ID不能为负数");
        }

        PermissionScopeEnum scope;
        PermissionTypeEnum parentType = null;
        if (parentId > 0) {
            PermissionDO parent = permissionMapper.selectById(parentId);
            if (parent == null) {
                throw new BaseBusinessException("父级权限节点不存在");
            }
            scope = PermissionScopeEnum.require(parent.getScope());
            parentType = PermissionTypeEnum.require(parent.getType());
        } else {
            scope = PermissionScopeEnum.requireOrDefault(dto.getScope(), PermissionScopeEnum.ADMIN);
        }
        validateParentChildType(parentType, type);

        PermissionDO entity = new PermissionDO();
        entity.setParentId(parentId);
        entity.setName(dto.getName().trim());
        entity.setCode(dto.getCode());
        entity.setPath(dto.getPath());
        entity.setActiveMenu(dto.getActiveMenu());
        entity.setIcon(normalizeBlankToNull(dto.getIcon()));
        entity.setDescription(normalizeBlankToNull(dto.getDescription()));
        entity.setSort(dto.getSort() == null ? 0 : dto.getSort());
        entity.setStatus(StringUtils.hasText(dto.getStatus()) ? dto.getStatus().trim() : PermissionConstants.STATUS_ENABLED);
        entity.setCreateBy(SecurityUtils.getUserIdOrNull());
        normalizeAndValidateEntity(entity, scope, type, accessMode, null);

        permissionMapper.insert(entity);
        evictPermissionCacheAfterCommit();
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(PermissionUpdateDTO dto) {
        PermissionDO existing = applyUpdate(dto);
        if (PermissionTypeEnum.DIR.getCode().equals(existing.getType())) {
            permissionMapper.deletePermissionApiByPermissionIds(Collections.singletonList(existing.getId()));
        }
        persistFullUpdate(existing);
        evictPermissionCacheAfterCommit();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(PermissionSaveDTO dto) {
        PermissionDO existing = applyUpdate(dto.getPermission());
        List<Map<String, String>> relations = ApiPathServiceImpl.extractApiRelations(dto.getApiPathTree());

        if (PermissionTypeEnum.DIR.getCode().equals(existing.getType()) && !relations.isEmpty()) {
            throw new BaseBusinessException("目录节点不允许绑定 API 路径");
        }

        Integer permissionId = existing.getId();
        permissionMapper.deletePermissionApiByPermissionIds(Collections.singletonList(permissionId));
        if (!relations.isEmpty()) {
            permissionMapper.insertPermissionApiRelation(permissionId, relations, LocalDateTime.now());
        }

        persistFullUpdate(existing);
        evictPermissionCacheAfterCommit();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchSort(PermissionBatchSortDTO dto) {
        List<PermissionBatchSortDTO.PermissionSortItemDTO> items = dto.getItems();
        if (CollectionUtils.isEmpty(items)) {
            throw new BaseBusinessException("排序项不能为空");
        }

        Set<Integer> seenIds = new HashSet<>();
        for (PermissionBatchSortDTO.PermissionSortItemDTO item : items) {
            if (!seenIds.add(item.getId())) {
                throw new BaseBusinessException("排序列表中存在重复节点ID: " + item.getId());
            }
            if (item.getParentId() < 0) {
                throw new BaseBusinessException("目标父节点ID不能为负数");
            }
        }

        List<PermissionDO> allNodes = permissionMapper.selectAllOrdered();
        Map<Integer, PermissionDO> nodeMap = allNodes.stream()
                .filter(n -> n.getId() != null)
                .collect(Collectors.toMap(PermissionDO::getId, Function.identity(), (a, b) -> a));

        // 构建覆盖后的目标 parentId 映射，在单次快照上统一校验防成环、跨端与父子类型约束
        Map<Integer, Integer> targetParentMap = new HashMap<>(nodeMap.size() * 2);
        for (PermissionDO node : allNodes) {
            targetParentMap.put(node.getId(), parentIdOf(node));
        }
        for (PermissionBatchSortDTO.PermissionSortItemDTO item : items) {
            if (!nodeMap.containsKey(item.getId())) {
                throw new BaseBusinessException("权限节点不存在: " + item.getId());
            }
            if (Objects.equals(item.getId(), item.getParentId())) {
                throw new BaseBusinessException("父节点不能为自身");
            }
            if (item.getParentId() > 0 && !nodeMap.containsKey(item.getParentId())) {
                throw new BaseBusinessException("目标父节点不存在: " + item.getParentId());
            }
            targetParentMap.put(item.getId(), item.getParentId());
        }

        for (PermissionBatchSortDTO.PermissionSortItemDTO item : items) {
            PermissionDO node = nodeMap.get(item.getId());
            PermissionTypeEnum parentType = null;
            if (item.getParentId() > 0) {
                PermissionDO parent = nodeMap.get(item.getParentId());
                if (!Objects.equals(parent.getScope(), node.getScope())) {
                    throw new BaseBusinessException("不允许跨端移动权限节点");
                }
                parentType = PermissionTypeEnum.require(parent.getType());
            }
            validateParentChildType(parentType, PermissionTypeEnum.require(node.getType()));
            assertNoCycle(item.getId(), item.getParentId(), targetParentMap);
        }

        for (PermissionBatchSortDTO.PermissionSortItemDTO item : items) {
            PermissionDO patch = new PermissionDO();
            patch.setId(item.getId());
            patch.setParentId(item.getParentId());
            patch.setSort(item.getSort());
            permissionMapper.updateById(patch);
        }
        evictPermissionCacheAfterCommit();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void toggleStatus(Integer id, String status) {
        if (!PermissionConstants.STATUS_ENABLED.equals(status) && !PermissionConstants.STATUS_DISABLED.equals(status)) {
            throw new BaseBusinessException("状态只能为0或1");
        }
        if (permissionMapper.selectById(id) == null) {
            throw new BaseBusinessException("权限节点不存在");
        }
        PermissionDO patch = new PermissionDO();
        patch.setId(id);
        patch.setStatus(status);
        permissionMapper.updateById(patch);
        evictPermissionCacheAfterCommit();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Integer id, boolean cascadeActions) {
        if (permissionMapper.selectById(id) == null) {
            throw new BaseBusinessException("权限节点不存在");
        }
        List<PermissionDO> children = permissionMapper.selectList(
                Wrappers.<PermissionDO>lambdaQuery().eq(PermissionDO::getParentId, id));
        if (!CollectionUtils.isEmpty(children)) {
            boolean hasNonActionChild = children.stream()
                    .anyMatch(c -> !PermissionTypeEnum.ACTION.getCode().equals(c.getType()));
            if (hasNonActionChild) {
                throw new BaseBusinessException("该节点下仍存在子目录、菜单或路由，请先删除子节点");
            }
            if (!cascadeActions) {
                throw new BaseBusinessException("该节点下存在 " + children.size() + " 个操作权限点，请确认级联删除操作");
            }
        }

        List<Integer> idsToDelete = new ArrayList<>();
        idsToDelete.add(id);
        if (!CollectionUtils.isEmpty(children)) {
            children.forEach(btn -> idsToDelete.add(btn.getId()));
        }

        permissionMapper.deletePermissionApiByPermissionIds(idsToDelete);
        permissionMapper.deleteRolePermissionByPermissionIds(idsToDelete);
        permissionMapper.delete(Wrappers.<PermissionDO>lambdaQuery().in(PermissionDO::getId, idsToDelete));
        evictPermissionCacheAfterCommit();
    }

    @Override
    public PermissionVO info(Integer id) {
        PermissionDO entity = permissionMapper.selectById(id);
        if (entity == null) {
            throw new BaseBusinessException("权限节点不存在");
        }
        return PermissionConvert.INSTANCE.toVO(entity);
    }

    @Override
    public PageResult<PermissionVO> queryPage(PermissionQueryDTO query) {
        PermissionQueryDTO param = query == null ? new PermissionQueryDTO() : query;
        if (StringUtils.hasText(param.getScope())) {
            param.setScope(PermissionScopeEnum.require(param.getScope()).getCode());
        }
        if (StringUtils.hasText(param.getType())) {
            param.setType(PermissionTypeEnum.require(param.getType()).getCode());
        }
        if (StringUtils.hasText(param.getAccessMode())) {
            param.setAccessMode(AccessModeEnum.require(param.getAccessMode()).getCode());
        }
        IPage<PermissionVO> mpPage = permissionMapper.selectPermissionPage(PageUtils.toPage(param), param);
        return PageUtils.toPageResult(mpPage);
    }

    @Override
    public List<PermissionTreeVO> tree(String scope, Boolean includeDisabled) {
        PermissionScopeEnum scopeEnum = PermissionScopeEnum.requireOrDefault(scope, PermissionScopeEnum.ADMIN);
        boolean keepDisabled = !Boolean.FALSE.equals(includeDisabled);

        List<PermissionDO> allPermissions = loadAllCached(cacheService, permissionMapper);
        Set<Integer> effectiveEnabledIds = computeEffectiveEnabledIds(allPermissions);

        List<PermissionDO> scopedNodes = allPermissions.stream()
                .filter(p -> scopeEnum.getCode().equals(p.getScope()))
                .filter(p -> keepDisabled || effectiveEnabledIds.contains(p.getId()))
                .sorted(PermissionConstants.PERMISSION_ORDER)
                .toList();

        return buildPermissionTree(scopedNodes, effectiveEnabledIds);
    }

    @Override
    public RolePermissionChooseVO roleChoose(Integer roleId, String scope) {
        if (roleId == null) {
            throw new BaseBusinessException("角色ID不能为空");
        }
        PermissionScopeEnum scopeEnum = PermissionScopeEnum.requireOrDefault(scope, PermissionScopeEnum.ADMIN);
        List<PermissionDO> allPermissions = loadAllCached(cacheService, permissionMapper);
        Set<Integer> effectiveEnabledIds = computeEffectiveEnabledIds(allPermissions);

        List<PermissionDO> scopeEnabledNodes = filterScopeEnabled(allPermissions, scopeEnum, effectiveEnabledIds);
        Set<Integer> rolePermIds;
        if (RoleConstants.ROLE_ADMIN_ID.equals(roleId)) {
            rolePermIds = scopeEnabledNodes.stream()
                    .filter(p -> AccessModeEnum.ROLE.getCode().equals(p.getAccessMode()))
                    .map(PermissionDO::getId)
                    .collect(Collectors.toSet());
        } else {
            List<Integer> rawIds = permissionMapper.selectPermissionIdsByRoleId(roleId);
            rolePermIds = rawIds == null ? Collections.emptySet() : new HashSet<>(rawIds);
        }

        Map<Integer, List<PermissionDO>> childrenByParent = groupByParent(scopeEnabledNodes);
        Set<Integer> checkedIds = new LinkedHashSet<>();
        Set<Integer> halfCheckedIds = new LinkedHashSet<>();
        Set<Integer> visited = new HashSet<>();

        for (PermissionDO root : childrenByParent.getOrDefault(PermissionConstants.ROOT_PARENT_ID, Collections.emptyList())) {
            classifyNodeSelection(root, childrenByParent, rolePermIds, checkedIds, halfCheckedIds, visited);
        }
        return new RolePermissionChooseVO(new ArrayList<>(checkedIds), new ArrayList<>(halfCheckedIds));
    }

    @Override
    public List<ApiPathServerTreeVO> apiPathTree(Integer permissionId) {
        return ApiPathServiceImpl.buildApiPathTree(
                apiPathMapper,
                (server, groupName) -> apiPathMapper.selectListByPermissionId(permissionId, server, groupName));
    }

    @Override
    public UserAccessVO myAccess(String scope) {
        PermissionScopeEnum scopeEnum = PermissionScopeEnum.requireOrDefault(scope, PermissionScopeEnum.FRONT);
        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        boolean superAdmin = PermissionConstants.isSuperAdmin(loginUser);

        // ADMIN 端对匿名用户或非后台准入用户直接返回空快照，避免泄露后台节点结构
        if (scopeEnum == PermissionScopeEnum.ADMIN
                && (loginUser == null || (!superAdmin && !loginUser.isAdmin()))) {
            return new UserAccessVO(scopeEnum.getCode(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }

        List<PermissionDO> allPermissions = loadAllCached(cacheService, permissionMapper);
        Set<Integer> effectiveEnabledIds = computeEffectiveEnabledIds(allPermissions);
        List<PermissionDO> scopeEnabled = filterScopeEnabled(allPermissions, scopeEnum, effectiveEnabledIds);
        Map<Integer, PermissionDO> scopeEnabledMap = scopeEnabled.stream()
                .filter(p -> p.getId() != null)
                .collect(Collectors.toMap(PermissionDO::getId, Function.identity(), (a, b) -> a));

        Set<Integer> visibleIds = resolveVisibleIds(scopeEnum, loginUser, superAdmin, scopeEnabled);
        List<PermissionNavTreeVO> menus = buildNavMenus(scopeEnabled, scopeEnabledMap, visibleIds);
        List<PermissionRouteVO> routes = buildRoutes(scopeEnabled, scopeEnabledMap, visibleIds);
        List<String> actionCodes = scopeEnabled.stream()
                .filter(p -> visibleIds.contains(p.getId()))
                .filter(p -> PermissionTypeEnum.ACTION.getCode().equals(p.getType()))
                .map(PermissionDO::getCode)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();

        return new UserAccessVO(scopeEnum.getCode(), menus, routes, actionCodes);
    }

    @Override
    public boolean hasCode(String code) {
        if (!StringUtils.hasText(code)) {
            return false;
        }
        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        if (PermissionConstants.isSuperAdmin(loginUser)) {
            return true;
        }

        String targetCode = code.trim();
        List<PermissionDO> allPermissions = loadAllCached(cacheService, permissionMapper);
        Set<Integer> effectiveEnabledIds = computeEffectiveEnabledIds(allPermissions);

        PermissionDO target = allPermissions.stream()
                .filter(p -> targetCode.equals(p.getCode()))
                .filter(p -> effectiveEnabledIds.contains(p.getId()))
                .findFirst()
                .orElse(null);
        if (target == null) {
            return false;
        }

        PermissionScopeEnum scopeEnum = PermissionScopeEnum.fromCode(target.getScope());
        if (scopeEnum == null || (scopeEnum == PermissionScopeEnum.ADMIN && (loginUser == null || !loginUser.isAdmin()))) {
            return false;
        }
        String accessMode = target.getAccessMode();
        if (AccessModeEnum.PUBLIC.getCode().equals(accessMode)) {
            return scopeEnum == PermissionScopeEnum.FRONT;
        }
        if (loginUser == null) {
            return false;
        }
        if (AccessModeEnum.LOGIN.getCode().equals(accessMode)) {
            return true;
        }
        if (CollectionUtils.isEmpty(loginUser.getRoleIds())) {
            return false;
        }
        for (Integer roleId : loginUser.getRoleIds()) {
            if (getOrLoadRolePermissionIds(roleId).contains(target.getId())) {
                return true;
            }
        }
        return false;
    }

    /* ========== 内部辅助方法 ========== */

    private PermissionDO applyUpdate(PermissionUpdateDTO dto) {
        PermissionDO existing = permissionMapper.selectById(dto.getId());
        if (existing == null) {
            throw new BaseBusinessException("权限节点不存在");
        }
        PermissionScopeEnum existingScope = PermissionScopeEnum.require(existing.getScope());
        if (StringUtils.hasText(dto.getScope()) && PermissionScopeEnum.require(dto.getScope()) != existingScope) {
            throw new BaseBusinessException("不允许修改权限节点所属端");
        }

        PermissionTypeEnum newType = PermissionTypeEnum.require(dto.getType());
        AccessModeEnum newAccessMode = StringUtils.hasText(dto.getAccessMode())
                ? AccessModeEnum.require(dto.getAccessMode())
                : AccessModeEnum.require(existing.getAccessMode());

        int existingParentId = parentIdOf(existing);
        int newParentId = dto.getParentId() == null ? existingParentId : dto.getParentId();
        if (newParentId < 0) {
            throw new BaseBusinessException("父节点ID不能为负数");
        }
        PermissionTypeEnum parentType = validateNewParent(dto.getId(), existingParentId, newParentId, existingScope.getCode());
        validateParentChildType(parentType, newType);

        List<PermissionDO> children = permissionMapper.selectList(
                Wrappers.<PermissionDO>lambdaQuery().eq(PermissionDO::getParentId, dto.getId()));
        if (!CollectionUtils.isEmpty(children)) {
            if (newType == PermissionTypeEnum.ACTION) {
                throw new BaseBusinessException("该节点下存在子节点，不能改为操作类型");
            }
            for (PermissionDO child : children) {
                PermissionTypeEnum childType = PermissionTypeEnum.fromCode(child.getType());
                if (childType != null) {
                    validateParentChildType(newType, childType);
                }
            }
        }

        existing.setParentId(newParentId);
        existing.setName(dto.getName().trim());
        existing.setCode(dto.getCode());
        existing.setPath(dto.getPath());
        existing.setActiveMenu(dto.getActiveMenu());
        existing.setIcon(normalizeBlankToNull(dto.getIcon()));
        existing.setDescription(normalizeBlankToNull(dto.getDescription()));
        if (dto.getSort() != null) {
            existing.setSort(dto.getSort());
        }
        if (StringUtils.hasText(dto.getStatus())) {
            existing.setStatus(dto.getStatus().trim());
        }
        normalizeAndValidateEntity(existing, existingScope, newType, newAccessMode, existing.getId());
        return existing;
    }

    /**
     * 统一校验 ADMIN 禁 PUBLIC、按类型归一化 code/path/activeMenu 并校验全局 code 唯一与同端 path 唯一
     */
    private void normalizeAndValidateEntity(PermissionDO entity,
                                            PermissionScopeEnum scope,
                                            PermissionTypeEnum type,
                                            AccessModeEnum accessMode,
                                            Integer excludeId) {
        if (scope == PermissionScopeEnum.ADMIN && accessMode == AccessModeEnum.PUBLIC) {
            throw new BaseBusinessException("后台管理端禁止配置匿名公开（PUBLIC）访问策略");
        }

        String code = normalizeBlankToNull(entity.getCode());
        String path = normalizeBlankToNull(entity.getPath());
        String activeMenu = normalizeBlankToNull(entity.getActiveMenu());
        if (type == PermissionTypeEnum.ACTION) {
            if (!StringUtils.hasText(code)) {
                throw new BaseBusinessException("操作节点必须填写权限标识码");
            }
            path = null;
            activeMenu = null;
        } else if (type == PermissionTypeEnum.MENU || type == PermissionTypeEnum.ROUTE) {
            if (!StringUtils.hasText(path)) {
                throw new BaseBusinessException("菜单与非菜单路由必须填写路由路径");
            }
            activeMenu = type == PermissionTypeEnum.ROUTE ? activeMenu : null;
        } else {
            activeMenu = null;
        }

        if (StringUtils.hasText(code)) {
            Long codeCount = permissionMapper.selectCount(Wrappers.<PermissionDO>lambdaQuery()
                    .eq(PermissionDO::getCode, code)
                    .ne(excludeId != null, PermissionDO::getId, excludeId));
            if (codeCount != null && codeCount > 0) {
                throw new BaseBusinessException("权限标识码已存在");
            }
        }
        if (StringUtils.hasText(path) && (type == PermissionTypeEnum.MENU || type == PermissionTypeEnum.ROUTE)) {
            Long pathCount = permissionMapper.selectCount(Wrappers.<PermissionDO>lambdaQuery()
                    .eq(PermissionDO::getScope, scope.getCode())
                    .in(PermissionDO::getType, PermissionTypeEnum.MENU.getCode(), PermissionTypeEnum.ROUTE.getCode())
                    .eq(PermissionDO::getPath, path)
                    .ne(excludeId != null, PermissionDO::getId, excludeId));
            if (pathCount != null && pathCount > 0) {
                throw new BaseBusinessException("同端下已存在相同路由路径");
            }
        }

        entity.setScope(scope.getCode());
        entity.setType(type.getCode());
        entity.setAccessMode(accessMode.getCode());
        entity.setCode(code);
        entity.setPath(path);
        entity.setActiveMenu(activeMenu);
    }

    private List<PermissionDO> filterScopeEnabled(List<PermissionDO> allPermissions,
                                                  PermissionScopeEnum scopeEnum,
                                                  Set<Integer> effectiveEnabledIds) {
        return allPermissions.stream()
                .filter(p -> scopeEnum.getCode().equals(p.getScope()) && effectiveEnabledIds.contains(p.getId()))
                .sorted(PermissionConstants.PERMISSION_ORDER)
                .toList();
    }

    private Set<Integer> resolveVisibleIds(PermissionScopeEnum scopeEnum,
                                           LoginUser loginUser,
                                           boolean superAdmin,
                                           List<PermissionDO> scopeEnabled) {
        Set<Integer> visibleIds = new HashSet<>();
        if (superAdmin) {
            scopeEnabled.forEach(node -> visibleIds.add(node.getId()));
            return visibleIds;
        }
        for (PermissionDO node : scopeEnabled) {
            String mode = node.getAccessMode();
            if ((AccessModeEnum.PUBLIC.getCode().equals(mode) && scopeEnum == PermissionScopeEnum.FRONT)
                    || (AccessModeEnum.LOGIN.getCode().equals(mode) && loginUser != null)) {
                visibleIds.add(node.getId());
            }
        }
        if (loginUser != null && !CollectionUtils.isEmpty(loginUser.getRoleIds())) {
            for (Integer roleId : loginUser.getRoleIds()) {
                visibleIds.addAll(getOrLoadRolePermissionIds(roleId));
            }
        }
        return visibleIds;
    }

    private List<PermissionNavTreeVO> buildNavMenus(List<PermissionDO> scopeEnabled,
                                                    Map<Integer, PermissionDO> scopeEnabledMap,
                                                    Set<Integer> visibleIds) {
        // 混合 accessMode 防断链：为所有可见 MENU 补齐沿 parentId 向上的全部有效启用 DIR 祖先
        Set<Integer> navIncludeIds = new HashSet<>();
        for (PermissionDO node : scopeEnabled) {
            if (!visibleIds.contains(node.getId()) || !PermissionTypeEnum.MENU.getCode().equals(node.getType())) {
                continue;
            }
            navIncludeIds.add(node.getId());
            Integer cursor = parentIdOf(node);
            Set<Integer> walked = new HashSet<>();
            while (cursor > 0 && walked.add(cursor)) {
                PermissionDO ancestor = scopeEnabledMap.get(cursor);
                if (ancestor == null) {
                    break;
                }
                if (PermissionTypeEnum.DIR.getCode().equals(ancestor.getType())) {
                    navIncludeIds.add(ancestor.getId());
                }
                cursor = parentIdOf(ancestor);
            }
        }

        List<PermissionDO> navNodes = scopeEnabled.stream()
                .filter(p -> navIncludeIds.contains(p.getId()))
                .toList();

        return buildNavChildren(PermissionConstants.ROOT_PARENT_ID, groupByParent(navNodes), new HashSet<>(Set.of(PermissionConstants.ROOT_PARENT_ID)));
    }

    private List<PermissionNavTreeVO> buildNavChildren(Integer parentId,
                                                       Map<Integer, List<PermissionDO>> groupMap,
                                                       Set<Integer> visited) {
        List<PermissionDO> children = groupMap.get(parentId);
        if (CollectionUtils.isEmpty(children)) {
            return new ArrayList<>();
        }
        List<PermissionNavTreeVO> result = new ArrayList<>();
        for (PermissionDO node : children) {
            if (node.getId() == null || !visited.add(node.getId())) {
                continue;
            }
            List<PermissionNavTreeVO> subChildren = buildNavChildren(node.getId(), groupMap, visited);
            // 递归裁剪不包含任何有效 MENU 后代的空 DIR
            if (PermissionTypeEnum.DIR.getCode().equals(node.getType()) && subChildren.isEmpty()) {
                continue;
            }
            PermissionNavTreeVO vo = PermissionConvert.INSTANCE.toNavTreeVO(node);
            vo.setChildren(subChildren);
            result.add(vo);
        }
        return result;
    }

    private List<PermissionRouteVO> buildRoutes(List<PermissionDO> scopeEnabled,
                                                Map<Integer, PermissionDO> scopeEnabledMap,
                                                Set<Integer> visibleIds) {
        return scopeEnabled.stream()
                .filter(p -> visibleIds.contains(p.getId()))
                .filter(p -> PermissionTypeEnum.MENU.getCode().equals(p.getType())
                        || PermissionTypeEnum.ROUTE.getCode().equals(p.getType()))
                .filter(p -> StringUtils.hasText(p.getPath()))
                .map(node -> {
                    PermissionRouteVO vo = PermissionConvert.INSTANCE.toRouteVO(node);
                    if (PermissionTypeEnum.MENU.getCode().equals(node.getType())) {
                        vo.setActiveMenu(node.getPath());
                    } else if (!StringUtils.hasText(vo.getActiveMenu())) {
                        vo.setActiveMenu(resolveNearestMenuAncestorPath(node, scopeEnabledMap));
                    }
                    return vo;
                })
                .toList();
    }

    private String resolveNearestMenuAncestorPath(PermissionDO node, Map<Integer, PermissionDO> scopeEnabledMap) {
        Integer cursor = parentIdOf(node);
        Set<Integer> visited = new HashSet<>();
        while (cursor > 0 && visited.add(cursor)) {
            PermissionDO ancestor = scopeEnabledMap.get(cursor);
            if (ancestor == null) {
                break;
            }
            if (PermissionTypeEnum.MENU.getCode().equals(ancestor.getType()) && StringUtils.hasText(ancestor.getPath())) {
                return ancestor.getPath();
            }
            cursor = parentIdOf(ancestor);
        }
        return null;
    }

    /**
     * 显式全列更新（避免 MyBatis-Plus 默认 NOT_NULL 策略吞掉清空为 null 的 code/path/activeMenu/icon/description）
     */
    private void persistFullUpdate(PermissionDO existing) {
        permissionMapper.update(null, Wrappers.<PermissionDO>lambdaUpdate()
                .set(PermissionDO::getParentId, existing.getParentId())
                .set(PermissionDO::getType, existing.getType())
                .set(PermissionDO::getName, existing.getName())
                .set(PermissionDO::getCode, existing.getCode())
                .set(PermissionDO::getPath, existing.getPath())
                .set(PermissionDO::getActiveMenu, existing.getActiveMenu())
                .set(PermissionDO::getIcon, existing.getIcon())
                .set(PermissionDO::getSort, existing.getSort())
                .set(PermissionDO::getAccessMode, existing.getAccessMode())
                .set(PermissionDO::getStatus, existing.getStatus())
                .set(PermissionDO::getDescription, existing.getDescription())
                .set(PermissionDO::getUpdateTime, LocalDateTime.now())
                .eq(PermissionDO::getId, existing.getId()));
    }

    private List<PermissionTreeVO> buildPermissionTree(List<PermissionDO> nodes, Set<Integer> effectiveEnabledIds) {
        if (CollectionUtils.isEmpty(nodes)) {
            return Collections.emptyList();
        }
        return buildPermissionChildren(PermissionConstants.ROOT_PARENT_ID, groupByParent(nodes),
                effectiveEnabledIds, new HashSet<>(Set.of(PermissionConstants.ROOT_PARENT_ID)));
    }

    private List<PermissionTreeVO> buildPermissionChildren(Integer parentId,
                                                           Map<Integer, List<PermissionDO>> groupMap,
                                                           Set<Integer> effectiveEnabledIds,
                                                           Set<Integer> visited) {
        List<PermissionDO> children = groupMap.get(parentId);
        if (CollectionUtils.isEmpty(children)) {
            return new ArrayList<>();
        }
        List<PermissionTreeVO> result = new ArrayList<>(children.size());
        for (PermissionDO node : children) {
            if (node.getId() == null || !visited.add(node.getId())) {
                continue;
            }
            PermissionTreeVO vo = PermissionConvert.INSTANCE.toTreeVO(node);
            vo.setEffectiveEnabled(effectiveEnabledIds.contains(node.getId()));
            vo.setChildren(buildPermissionChildren(node.getId(), groupMap, effectiveEnabledIds, visited));
            result.add(vo);
        }
        return result;
    }

    /**
     * 后序遍历判定角色授权树回显态：实质节点按自身独立归类，ROLE DIR 按子树 ROLE 覆盖比例归入全选/半选。
     */
    private SelectionStat classifyNodeSelection(PermissionDO node,
                                                Map<Integer, List<PermissionDO>> childrenByParent,
                                                Set<Integer> rolePermIds,
                                                Set<Integer> checkedIds,
                                                Set<Integer> halfCheckedIds,
                                                Set<Integer> visited) {
        if (node.getId() == null || !visited.add(node.getId())) {
            return SelectionStat.EMPTY;
        }
        int totalRoleNodes = 0;
        int selectedRoleNodes = 0;
        for (PermissionDO child : childrenByParent.getOrDefault(node.getId(), Collections.emptyList())) {
            SelectionStat childStat = classifyNodeSelection(child, childrenByParent, rolePermIds, checkedIds, halfCheckedIds, visited);
            totalRoleNodes += childStat.totalRoleNodes();
            selectedRoleNodes += childStat.selectedRoleNodes();
        }

        boolean isRoleMode = AccessModeEnum.ROLE.getCode().equals(node.getAccessMode());
        if (PermissionTypeEnum.DIR.getCode().equals(node.getType())) {
            if (isRoleMode) {
                if (totalRoleNodes > 0) {
                    if (selectedRoleNodes == totalRoleNodes) {
                        checkedIds.add(node.getId());
                    } else if (selectedRoleNodes > 0) {
                        halfCheckedIds.add(node.getId());
                    }
                } else if (rolePermIds.contains(node.getId())) {
                    checkedIds.add(node.getId());
                    return new SelectionStat(1, 1);
                }
            }
            return new SelectionStat(totalRoleNodes, selectedRoleNodes);
        }

        if (isRoleMode) {
            boolean selected = rolePermIds.contains(node.getId());
            if (selected) {
                checkedIds.add(node.getId());
            }
            return new SelectionStat(totalRoleNodes + 1, selectedRoleNodes + (selected ? 1 : 0));
        }
        return new SelectionStat(totalRoleNodes, selectedRoleNodes);
    }

    private Map<Integer, List<PermissionDO>> groupByParent(List<PermissionDO> nodes) {
        return nodes.stream().collect(Collectors.groupingBy(this::parentIdOf, LinkedHashMap::new, Collectors.toList()));
    }

    private List<Integer> getOrLoadRolePermissionIds(Integer roleId) {
        if (roleId == null) {
            return Collections.emptyList();
        }
        String hashKey = PermissionConstants.ROLE_PERMISSIONS.prefix();
        String field = String.valueOf(roleId);
        PermissionIdListCache cached = cacheService.hGet(hashKey, field, PermissionIdListCache.class);
        if (cached != null && cached.getPermissionIds() != null) {
            return cached.getPermissionIds();
        }
        List<Integer> loaded = permissionMapper.selectPermissionIdsByRoleId(roleId);
        if (loaded == null) {
            loaded = Collections.emptyList();
        }
        cacheService.hSet(hashKey, field, new PermissionIdListCache(loaded));
        Long ttl = cacheService.getExpire(hashKey);
        if (ttl != null && ttl == -1L) {
            cacheService.expire(hashKey, PermissionConstants.ROLE_PERMISSIONS.ttl());
        }
        return loaded;
    }

    private PermissionTypeEnum validateNewParent(Integer selfId, int existingParentId, int newParentId, String selfScope) {
        if (Objects.equals(selfId, newParentId)) {
            throw new BaseBusinessException("父节点不能为自身");
        }
        if (newParentId <= 0) {
            return null;
        }
        PermissionDO directParent = permissionMapper.selectById(newParentId);
        if (directParent == null) {
            throw new BaseBusinessException("父级权限节点不存在");
        }
        if (!Objects.equals(directParent.getScope(), selfScope)) {
            throw new BaseBusinessException("不允许跨端移动权限节点");
        }
        // 父节点未变化时仅需校验直属父类型，避免沿祖先链重复查库
        if (newParentId == existingParentId) {
            return PermissionTypeEnum.require(directParent.getType());
        }
        Set<Integer> visited = new HashSet<>();
        Integer cursor = newParentId;
        while (cursor != null && cursor > 0 && visited.add(cursor)) {
            if (Objects.equals(cursor, selfId)) {
                throw new BaseBusinessException("不能将父节点设置为自身的下级节点");
            }
            PermissionDO ancestor = Objects.equals(cursor, newParentId) ? directParent : permissionMapper.selectById(cursor);
            if (ancestor == null) {
                break;
            }
            cursor = ancestor.getParentId();
        }
        return PermissionTypeEnum.require(directParent.getType());
    }

    private void assertNoCycle(Integer nodeId, Integer targetParentId, Map<Integer, Integer> targetParentMap) {
        Integer cursor = targetParentId;
        Set<Integer> visited = new HashSet<>();
        while (cursor != null && cursor > 0) {
            if (Objects.equals(cursor, nodeId)) {
                throw new BaseBusinessException("不能将节点移动到自身或其下级节点中");
            }
            if (!visited.add(cursor)) {
                throw new BaseBusinessException("目标排序结构存在循环引用");
            }
            cursor = targetParentMap.get(cursor);
        }
    }

    private void validateParentChildType(PermissionTypeEnum parentType, PermissionTypeEnum childType) {
        if (parentType == null) {
            if (childType == PermissionTypeEnum.ACTION) {
                throw new BaseBusinessException("操作节点不允许挂载在根节点下");
            }
            return;
        }
        switch (parentType) {
            case DIR -> {
                if (childType == PermissionTypeEnum.ACTION) {
                    throw new BaseBusinessException("目录下不允许直接挂载操作节点");
                }
            }
            case MENU -> {
                if (childType == PermissionTypeEnum.DIR) {
                    throw new BaseBusinessException("菜单下不允许挂载目录节点");
                }
            }
            case ROUTE -> {
                if (childType != PermissionTypeEnum.ROUTE && childType != PermissionTypeEnum.ACTION) {
                    throw new BaseBusinessException("非菜单路由下仅允许挂载子路由或操作节点");
                }
            }
            case ACTION -> throw new BaseBusinessException("操作节点为叶子节点，不允许挂载任何子节点");
        }
    }

    private int parentIdOf(PermissionDO node) {
        return node.getParentId() == null ? PermissionConstants.ROOT_PARENT_ID : node.getParentId();
    }

    private String normalizeBlankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private void evictPermissionCacheAfterCommit() {
        TransactionUtils.afterCommit(() -> {
            cacheService.delete(PermissionConstants.ALL_PERMISSIONS);
            cacheService.delete(PermissionConstants.ROLE_PERMISSIONS);
            cacheService.delete(RoleConstants.API_PATH_AUTH);
        });
    }

    private record SelectionStat(int totalRoleNodes, int selectedRoleNodes) {
        static final SelectionStat EMPTY = new SelectionStat(0, 0);
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PermissionIdListCache implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private List<Integer> permissionIds;
    }

}
