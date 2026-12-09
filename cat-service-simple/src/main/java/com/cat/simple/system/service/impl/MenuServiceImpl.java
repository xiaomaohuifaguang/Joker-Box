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
import com.cat.simple.system.constant.MenuConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.mapper.MenuMapper;
import com.cat.simple.system.model.convert.MenuConvert;
import com.cat.simple.system.model.dto.MenuCreateDTO;
import com.cat.simple.system.model.dto.MenuQueryDTO;
import com.cat.simple.system.model.dto.MenuSaveDTO;
import com.cat.simple.system.model.dto.MenuUpdateDTO;
import com.cat.simple.system.model.entity.MenuDO;
import com.cat.simple.system.model.vo.ApiPathBindVO;
import com.cat.simple.system.model.vo.ApiPathGroupVO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.MenuTreeVO;
import com.cat.simple.system.model.vo.MenuVO;
import com.cat.simple.system.service.MenuService;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 菜单管理服务实现
 */
@Service
@RequiredArgsConstructor
public class MenuServiceImpl implements MenuService {

    private final MenuMapper menuMapper;
    private final ApiPathMapper apiPathMapper;
    private final CacheService cacheService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(MenuCreateDTO dto) {
        Integer menuType = dto.getMenuType() == null ? MenuConstants.MENU_TYPE_ADMIN : dto.getMenuType();
        Integer parentId = dto.getParentId() == null ? menuType : dto.getParentId();
        validateParentExists(parentId);

        MenuDO entity = MenuConvert.INSTANCE.toDO(dto);
        entity.setMenuType(menuType);
        entity.setParentId(parentId);
        entity.setWhiteList("1".equals(dto.getWhiteList()) ? "1" : "0");
        Integer currentUserId = SecurityUtils.getUserIdOrNull();
        entity.setUserId(currentUserId == null ? null : String.valueOf(currentUserId));

        menuMapper.insert(entity);
        evictMenuCacheAfterCommit();
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Integer id) {
        MenuDO existing = menuMapper.selectById(id);
        if (existing == null) {
            throw new BaseBusinessException("菜单不存在");
        }
        Long childCount = menuMapper.selectCount(
                Wrappers.<MenuDO>lambdaQuery().eq(MenuDO::getParentId, id));
        if (childCount != null && childCount > 0) {
            throw new BaseBusinessException("该菜单下仍存在子菜单，请先删除子菜单");
        }
        menuMapper.deleteMenuApiRelation(id);
        menuMapper.deleteRoleMenuByMenuId(id);
        menuMapper.deleteById(id);
        evictMenuCacheAfterCommit();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(MenuUpdateDTO dto) {
        MenuDO existing = menuMapper.selectById(dto.getId());
        if (existing == null) {
            throw new BaseBusinessException("菜单不存在");
        }
        if (dto.getParentId() != null) {
            validateNewParent(dto.getId(), dto.getParentId());
        }

        MenuConvert.INSTANCE.updateDO(dto, existing);
        menuMapper.updateById(existing);
        evictMenuCacheAfterCommit();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(MenuSaveDTO dto) {
        MenuUpdateDTO menuDto = dto.getMenu();
        Integer menuId = menuDto.getId();
        MenuDO existing = menuMapper.selectById(menuId);
        if (existing == null) {
            throw new BaseBusinessException("菜单不存在");
        }
        if (menuDto.getParentId() != null) {
            validateNewParent(menuId, menuDto.getParentId());
        }

        List<Map<String, String>> relations = extractApiRelations(dto.getApiPathTree());
        menuMapper.deleteMenuApiRelation(menuId);
        if (!relations.isEmpty()) {
            menuMapper.insertMenuApiRelation(menuId, relations, LocalDateTime.now());
        }

        MenuConvert.INSTANCE.updateDO(menuDto, existing);
        menuMapper.updateById(existing);
        evictMenuCacheAfterCommit();
    }

    @Override
    public MenuVO info(Integer id) {
        MenuDO entity = menuMapper.selectById(id);
        if (entity == null) {
            throw new BaseBusinessException("菜单不存在");
        }
        return MenuConvert.INSTANCE.toVO(entity);
    }

    @Override
    public PageResult<MenuVO> queryPage(MenuQueryDTO query) {
        MenuQueryDTO param = query == null ? new MenuQueryDTO() : query;
        IPage<MenuVO> mpPage = menuMapper.selectMenuPage(PageUtils.toPage(param), param);
        return PageUtils.toPageResult(mpPage);
    }

    @Override
    public List<MenuTreeVO> queryAllByAuth(Integer menuType) {
        int rootParentId = menuType == null ? MenuConstants.MENU_TYPE_ADMIN : menuType;
        List<MenuDO> authorizedMenus = loadMenusForCurrentUser();
        return buildMenuTree(authorizedMenus, rootParentId);
    }

    @Override
    public List<MenuTreeVO> queryAll(Integer menuType) {
        int rootParentId = menuType == null ? MenuConstants.MENU_TYPE_ADMIN : menuType;
        List<MenuDO> allMenus = getAllMenusCached();
        return buildMenuTree(allMenus, rootParentId);
    }

    @Override
    public List<Integer> queryMenuChoose(Integer roleId, Integer menuType) {
        int rootParentId = menuType == null ? MenuConstants.MENU_TYPE_ADMIN : menuType;
        boolean isAdminRole = MenuConstants.ROLE_ADMIN_ID.equals(roleId);
        List<MenuDO> roleMenus = menuMapper.queryAllByAuth(Collections.singletonList(roleId), isAdminRole);
        Set<Integer> allowedIds = roleMenus.stream()
                .map(MenuDO::getId)
                .collect(Collectors.toSet());

        List<MenuTreeVO> fullTree = queryAll(rootParentId);
        List<Integer> result = new ArrayList<>();
        collectChosenIds(fullTree, allowedIds, result);
        return result;
    }

    @Override
    public List<ApiPathServerTreeVO> apiPathTree(Integer menuId) {
        List<String> servers = apiPathMapper.selectServers();
        List<ApiPathServerTreeVO> result = new ArrayList<>(servers.size());
        for (String server : servers) {
            List<String> groups = apiPathMapper.selectGroups(server);
            List<ApiPathGroupVO> groupVos = new ArrayList<>(groups.size());
            for (String groupName : groups) {
                List<ApiPathBindVO> apiPaths = apiPathMapper.selectListByMenuId(menuId, server, groupName);
                groupVos.add(new ApiPathGroupVO(groupName, apiPaths));
            }
            result.add(new ApiPathServerTreeVO(server, groupVos));
        }
        return result;
    }

    @Override
    public List<String> queryAllPathByAuth() {
        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        if (loginUser == null || (!loginUser.isAdmin() && CollectionUtils.isEmpty(loginUser.getRoleIds()))) {
            return Collections.emptyList();
        }
        return loadMenusForCurrentUser().stream()
                .map(MenuDO::getPath)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
    }

    /* ========== 内部辅助方法 ========== */

    private List<MenuDO> getAllMenusCached() {
        List<MenuDO> cached = cacheService.getListOrLoad(
                MenuConstants.ALL_MENUS,
                MenuDO.class,
                () -> menuMapper.queryAllByAuth(null, true)
        );
        return cached == null ? Collections.emptyList() : cached;
    }

    private List<MenuDO> loadMenusForCurrentUser() {
        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        if (loginUser == null) {
            return getOrLoadRoleMenus(MenuConstants.ANONYMOUS_ROLE, null, false);
        }

        List<Integer> roleIds = loginUser.getRoleIds() == null ? Collections.emptyList() : loginUser.getRoleIds();
        if (loginUser.isAdmin() || roleIds.contains(MenuConstants.ROLE_ADMIN_ID)) {
            return getAllMenusCached();
        }
        if (roleIds.isEmpty()) {
            return getOrLoadRoleMenus(MenuConstants.ANONYMOUS_ROLE, null, false);
        }

        Map<Integer, MenuDO> merged = new LinkedHashMap<>();
        for (Integer roleId : roleIds) {
            List<MenuDO> roleMenus = getOrLoadRoleMenus(String.valueOf(roleId), roleId, false);
            for (MenuDO menu : roleMenus) {
                merged.putIfAbsent(menu.getId(), menu);
            }
        }
        return new ArrayList<>(merged.values());
    }

    private List<MenuDO> getOrLoadRoleMenus(String field, Integer roleId, boolean isAdmin) {
        String hashKey = MenuConstants.ROLE_MENUS.prefix();
        MenuListCache cached = cacheService.hGet(hashKey, field, MenuListCache.class);
        if (cached != null && cached.getMenus() != null) {
            return cached.getMenus();
        }
        List<Integer> roleIdList = roleId == null ? null : Collections.singletonList(roleId);
        List<MenuDO> loaded = menuMapper.queryAllByAuth(roleIdList, isAdmin);
        if (loaded == null) {
            loaded = Collections.emptyList();
        }
        cacheService.hSet(hashKey, field, new MenuListCache(loaded));
        Long ttl = cacheService.getExpire(hashKey);
        if (ttl != null && ttl == -1L) {
            cacheService.expire(hashKey, MenuConstants.ROLE_MENUS.ttl());
        }
        return loaded;
    }

    private List<MenuTreeVO> buildMenuTree(List<MenuDO> menus, int rootParentId) {
        if (CollectionUtils.isEmpty(menus)) {
            return Collections.emptyList();
        }
        Map<Integer, List<MenuDO>> groupMap = menus.stream()
                .filter(menu -> menu.getParentId() != null)
                .collect(Collectors.groupingBy(MenuDO::getParentId));

        Set<Integer> visited = new HashSet<>();
        visited.add(rootParentId);
        return buildChildren(rootParentId, groupMap, visited);
    }

    private List<MenuTreeVO> buildChildren(Integer parentId,
                                           Map<Integer, List<MenuDO>> groupMap,
                                           Set<Integer> visited) {
        List<MenuDO> children = groupMap.get(parentId);
        if (CollectionUtils.isEmpty(children)) {
            return new ArrayList<>();
        }
        List<MenuTreeVO> result = new ArrayList<>(children.size());
        for (MenuDO menu : children) {
            if (menu.getId() == null || !visited.add(menu.getId())) {
                continue;
            }
            MenuTreeVO node = MenuConvert.INSTANCE.toTreeVO(menu);
            node.setChildren(buildChildren(menu.getId(), groupMap, visited));
            result.add(node);
        }
        return result;
    }

    private void collectChosenIds(List<MenuTreeVO> nodes, Set<Integer> allowedIds, List<Integer> collector) {
        if (CollectionUtils.isEmpty(nodes)) {
            return;
        }
        for (MenuTreeVO node : nodes) {
            if (allowedIds.contains(node.getId())) {
                collector.add(node.getId());
            }
            collectChosenIds(node.getChildren(), allowedIds, collector);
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

    private void validateParentExists(Integer parentId) {
        if (parentId == null || parentId < 0) {
            return;
        }
        if (menuMapper.selectById(parentId) == null) {
            throw new BaseBusinessException("父级菜单不存在");
        }
    }

    private void validateNewParent(Integer selfId, Integer newParentId) {
        if (Objects.equals(selfId, newParentId)) {
            throw new BaseBusinessException("父级菜单不能为自身");
        }
        if (newParentId < 0) {
            return;
        }
        Set<Integer> visited = new HashSet<>();
        Integer cursor = newParentId;
        boolean first = true;
        while (cursor != null && cursor >= 0 && visited.add(cursor)) {
            if (Objects.equals(cursor, selfId)) {
                throw new BaseBusinessException("不能将父级菜单设置为自身的下级菜单");
            }
            MenuDO ancestor = menuMapper.selectById(cursor);
            if (ancestor == null) {
                if (first) {
                    throw new BaseBusinessException("父级菜单不存在");
                }
                break;
            }
            first = false;
            cursor = ancestor.getParentId();
        }
    }

    private void evictMenuCacheAfterCommit() {
        TransactionUtils.afterCommit(() -> {
            cacheService.delete(MenuConstants.ALL_MENUS);
            cacheService.delete(MenuConstants.ROLE_MENUS);
            cacheService.delete(RoleConstants.API_PATH_AUTH);
        });
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MenuListCache implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private List<MenuDO> menus;
    }

}
