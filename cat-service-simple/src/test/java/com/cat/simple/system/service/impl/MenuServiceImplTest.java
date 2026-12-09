package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.constant.MenuConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.mapper.MenuMapper;
import com.cat.simple.system.model.dto.MenuCreateDTO;
import com.cat.simple.system.model.dto.MenuSaveDTO;
import com.cat.simple.system.model.dto.MenuUpdateDTO;
import com.cat.simple.system.model.entity.MenuDO;
import com.cat.simple.system.model.vo.ApiPathBindVO;
import com.cat.simple.system.model.vo.ApiPathGroupVO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.MenuTreeVO;
import com.cat.simple.system.model.vo.MenuVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * MenuServiceImpl L1 纯单元测试：覆盖防成环校验、子菜单删前保护、API 树绑定过滤与权限菜单树构建。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MenuServiceImpl 菜单服务单元测试")
class MenuServiceImplTest {

    @Mock
    private MenuMapper menuMapper;
    @Mock
    private ApiPathMapper apiPathMapper;
    @Mock
    private CacheService cacheService;

    @InjectMocks
    private MenuServiceImpl menuService;

    @AfterEach
    void tearDown() {
        TestSecuritySupport.clear();
    }

    @Test
    @DisplayName("删除菜单时存在子菜单应拒绝删除；无子菜单时应级联删关联并清缓存")
    void removeShouldGuardChildMenusAndEvictCachesWhenEmpty() {
        // given: 有子菜单
        when(menuMapper.selectById(10)).thenReturn(buildMenu(10, -1, "/sys", "系统"));
        when(menuMapper.selectCount(any())).thenReturn(2L);

        assertThatThrownBy(() -> menuService.remove(10))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("该菜单下仍存在子菜单，请先删除子菜单");
        verify(menuMapper, never()).deleteById(any(Integer.class));

        // given: 无子菜单
        when(menuMapper.selectCount(any())).thenReturn(0L);
        menuService.remove(10);

        verify(menuMapper).deleteMenuApiRelation(10);
        verify(menuMapper).deleteRoleMenuByMenuId(10);
        verify(menuMapper).deleteById(10);
        verify(cacheService).delete(MenuConstants.ALL_MENUS);
        verify(cacheService).delete(MenuConstants.ROLE_MENUS);
        verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
    }

    @Test
    @DisplayName("修改菜单父级为自身或自身的下级子菜单时应拦截防成环")
    void updateShouldRejectSelfOrDescendantAsParent() {
        // 链条：10 -> 20 -> 30，试图把 10 的父级设为 10 或 30
        when(menuMapper.selectById(10)).thenReturn(buildMenu(10, -1, "/a", "A"));
        when(menuMapper.selectById(30)).thenReturn(buildMenu(30, 20, "/a/b/c", "C"));
        when(menuMapper.selectById(20)).thenReturn(buildMenu(20, 10, "/a/b", "B"));

        MenuUpdateDTO selfParent = new MenuUpdateDTO();
        selfParent.setId(10);
        selfParent.setParentId(10);

        assertThatThrownBy(() -> menuService.update(selfParent))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("父级菜单不能为自身");

        MenuUpdateDTO descendantParent = new MenuUpdateDTO();
        descendantParent.setId(10);
        descendantParent.setParentId(30);

        assertThatThrownBy(() -> menuService.update(descendantParent))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("不能将父级菜单设置为自身的下级菜单");

        verify(menuMapper, never()).updateById(any(MenuDO.class));
        verifyNoInteractions(cacheService);
    }

    @Test
    @DisplayName("保存菜单及关联 API 应跳过 roleBind=false 项并清理菜单与鉴权缓存")
    void saveShouldFilterUnboundApisAndEvictCaches() {
        when(menuMapper.selectById(10)).thenReturn(buildMenu(10, -1, "/sys", "系统"));

        ApiPathBindVO keep = new ApiPathBindVO();
        keep.setPath("/menu/queryPage");
        keep.setRoleBind(true);

        ApiPathBindVO skip = new ApiPathBindVO();
        skip.setPath("/menu/remove");
        skip.setRoleBind(false);

        MenuUpdateDTO menuDto = new MenuUpdateDTO();
        menuDto.setId(10);
        menuDto.setName("系统管理");
        menuDto.setPath("/sys");

        MenuSaveDTO saveDto = new MenuSaveDTO();
        saveDto.setMenu(menuDto);
        saveDto.setApiPathTree(List.of(new ApiPathServerTreeVO("joker-box",
                List.of(new ApiPathGroupVO("菜单管理", List.of(keep, skip))))));

        // when
        menuService.save(saveDto);

        // then
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Map<String, String>>> captor = ArgumentCaptor.forClass(List.class);
        verify(menuMapper).deleteMenuApiRelation(10);
        verify(menuMapper).insertMenuApiRelation(eq(10), captor.capture(), any(LocalDateTime.class));
        assertThat(captor.getValue())
                .extracting(m -> m.get("apiPath"))
                .containsExactly("/menu/queryPage");
        verify(cacheService).delete(MenuConstants.ALL_MENUS);
        verify(cacheService).delete(MenuConstants.ROLE_MENUS);
        verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
    }

    @Test
    @DisplayName("管理员查询授权菜单树与路径应从全量菜单缓存组装层级；未登录查路径返回空列表")
    void queryAllByAuthAndPathsShouldBuildTreeForAdminAndEmptyForAnonymous() {
        // 未登录查路径
        assertThat(menuService.queryAllPathByAuth()).isEmpty();

        // 管理员查树与路径
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.adminUser());
        MenuDO root = buildMenu(1, MenuConstants.MENU_TYPE_ADMIN, "/system", "系统");
        MenuDO child = buildMenu(2, 1, "/system/user", "用户");
        when(cacheService.getListOrLoad(eq(MenuConstants.ALL_MENUS), eq(MenuDO.class), any()))
                .thenReturn(List.of(root, child));

        List<MenuTreeVO> tree = menuService.queryAllByAuth(MenuConstants.MENU_TYPE_ADMIN);
        List<String> paths = menuService.queryAllPathByAuth();

        assertThat(tree).hasSize(1);
        assertThat(tree.get(0).getId()).isEqualTo(1);
        assertThat(tree.get(0).getChildren()).extracting(MenuTreeVO::getId).containsExactly(2);
        assertThat(paths).containsExactly("/system", "/system/user");
    }

    @Test
    @DisplayName("新增菜单、普通多角色合并菜单树、已选菜单与 API 关系树应正常工作")
    void addMultiRoleMergeChooseAndApiTreeShouldWork() {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.user(1001, "alice", "爱丽丝", List.of(2, 3), List.of(), false));

        // 1. 新增菜单默认后台根 -1
        MenuCreateDTO createDto = new MenuCreateDTO();
        createDto.setName("看板");
        createDto.setPath("/board");
        doAnswer(inv -> {
            MenuDO m = inv.getArgument(0);
            m.setId(50);
            return 1;
        }).when(menuMapper).insert(any(MenuDO.class));
        assertThat(menuService.add(createDto)).isEqualTo(50);
        verify(cacheService).delete(MenuConstants.ALL_MENUS);

        // 2. 详情与分页
        when(menuMapper.selectById(50)).thenReturn(buildMenu(50, -1, "/board", "看板"));
        assertThat(menuService.info(50).getName()).isEqualTo("看板");

        MenuVO pageItem = new MenuVO();
        pageItem.setId(50);
        Page<MenuVO> mpPage = new Page<>(1, 10, 1);
        mpPage.setRecords(List.of(pageItem));
        when(menuMapper.selectMenuPage(any(IPage.class), any())).thenReturn(mpPage);
        assertThat(menuService.queryPage(null).getTotal()).isEqualTo(1L);

        // 3. 普通用户多角色菜单合并（角色 2 命中缓存，角色 3 未命中回源并设 TTL）
        String hashKey = MenuConstants.ROLE_MENUS.prefix();
        MenuDO m1 = buildMenu(1, -1, "/a", "A");
        MenuDO m2 = buildMenu(2, -1, "/b", "B");
        when(cacheService.hGet(hashKey, "2", MenuServiceImpl.MenuListCache.class))
                .thenReturn(new MenuServiceImpl.MenuListCache(List.of(m1)));
        when(cacheService.hGet(hashKey, "3", MenuServiceImpl.MenuListCache.class)).thenReturn(null);
        when(menuMapper.queryAllByAuth(List.of(3), false)).thenReturn(List.of(m1, m2));
        when(cacheService.getExpire(hashKey)).thenReturn(-1L);

        List<MenuTreeVO> userTree = menuService.queryAllByAuth(-1);
        assertThat(userTree).extracting(MenuTreeVO::getId).containsExactly(1, 2);
        verify(cacheService).expire(hashKey, MenuConstants.ROLE_MENUS.ttl());

        // 4. 角色已选菜单 ID 集合 & API 路径树
        when(cacheService.getListOrLoad(eq(MenuConstants.ALL_MENUS), eq(MenuDO.class), any()))
                .thenReturn(List.of(m1, m2));
        when(menuMapper.queryAllByAuth(List.of(2), false)).thenReturn(List.of(m2));
        assertThat(menuService.queryMenuChoose(2, -1)).containsExactly(2);

        when(apiPathMapper.selectServers()).thenReturn(List.of("joker-box"));
        when(apiPathMapper.selectGroups("joker-box")).thenReturn(List.of("菜单管理"));
        when(apiPathMapper.selectListByMenuId(50, "joker-box", "菜单管理")).thenReturn(List.of(new ApiPathBindVO()));
        assertThat(menuService.apiPathTree(50)).hasSize(1);
    }

    private static MenuDO buildMenu(Integer id, Integer parentId, String path, String name) {
        MenuDO menu = new MenuDO();
        menu.setId(id);
        menu.setParentId(parentId);
        menu.setPath(path);
        menu.setName(name);
        menu.setMenuType(MenuConstants.MENU_TYPE_ADMIN);
        return menu;
    }

}
