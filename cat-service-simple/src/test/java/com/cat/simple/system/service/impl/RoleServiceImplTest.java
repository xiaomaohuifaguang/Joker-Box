package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.simple.system.constant.MenuConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.mapper.MenuMapper;
import com.cat.simple.system.mapper.RoleMapper;
import com.cat.simple.system.model.dto.RoleSaveDTO;
import com.cat.simple.system.model.dto.RoleUpdateDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.entity.MenuDO;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.vo.ApiPathBindVO;
import com.cat.simple.system.model.vo.ApiPathGroupVO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.RoleVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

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
 * RoleServiceImpl L1 纯单元测试：覆盖接口鉴权裁决、防 404 缓存膨胀、内置角色保护与权限保存清缓存。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RoleServiceImpl 角色服务单元测试")
class RoleServiceImplTest {

    @Mock
    private RoleMapper roleMapper;
    @Mock
    private ApiPathMapper apiPathMapper;
    @Mock
    private MenuMapper menuMapper;
    @Mock
    private CacheService cacheService;

    @InjectMocks
    private RoleServiceImpl roleService;

    @Nested
    @DisplayName("接口权限裁决（allow）")
    class AllowTests {

        @Test
        @DisplayName("超管角色应直接放行，无需查缓存或数据库")
        void allowShouldShortCircuitTrueForAdminRole() {
            boolean allowed = roleService.allow(List.of(RoleConstants.ROLE_ADMIN_ID), "joker-box", "/user/delete");

            assertThat(allowed).isTrue();
            verifyNoInteractions(cacheService, apiPathMapper, roleMapper);
        }

        @Test
        @DisplayName("未在 cat_api_path 注册的路径应拒绝访问，且不写入 Redis Hash（防 404 扫描撑爆缓存）")
        void allowShouldRejectUnregisteredPathWithoutCaching() {
            String hashKey = RoleConstants.API_PATH_AUTH.prefix();
            when(cacheService.hGet(hashKey, "joker-box:/random/404", RoleServiceImpl.ApiPathPermissionCache.class))
                    .thenReturn(null);
            when(apiPathMapper.selectOne(any())).thenReturn(null);

            boolean allowed = roleService.allow(List.of(2), "joker-box", "/random/404");

            assertThat(allowed).isFalse();
            verify(cacheService, never()).hSet(any(), any(), any());
        }

        @Test
        @DisplayName("动态白名单路径应放行（即使未登录传空角色），回源后写入缓存并补设 TTL")
        void allowShouldPermitWhitelistPathAndSetHashTtl() {
            String hashKey = RoleConstants.API_PATH_AUTH.prefix();
            ApiPathDO apiPath = new ApiPathDO();
            apiPath.setServer("joker-box");
            apiPath.setPath("/public/ping");
            apiPath.setWhiteList("1");

            when(cacheService.hGet(hashKey, "joker-box:/public/ping", RoleServiceImpl.ApiPathPermissionCache.class))
                    .thenReturn(null);
            when(apiPathMapper.selectOne(any())).thenReturn(apiPath);
            when(cacheService.getExpire(hashKey)).thenReturn(-1L);

            boolean allowed = roleService.allow(Collections.emptyList(), "joker-box", "/public/ping");

            assertThat(allowed).isTrue();
            verify(cacheService).hSet(eq(hashKey), eq("joker-box:/public/ping"), any(RoleServiceImpl.ApiPathPermissionCache.class));
            verify(cacheService).expire(hashKey, RoleConstants.API_PATH_AUTH.ttl());
        }

        @Test
        @DisplayName("命中鉴权缓存时应按允许角色集合裁决，不触发数据库查询")
        void allowShouldDecideFromCachedPermissionWithoutDbHit() {
            String hashKey = RoleConstants.API_PATH_AUTH.prefix();
            RoleServiceImpl.ApiPathPermissionCache cached =
                    new RoleServiceImpl.ApiPathPermissionCache(false, Set.of(3, 5));
            when(cacheService.hGet(hashKey, "joker-box:/role/info", RoleServiceImpl.ApiPathPermissionCache.class))
                    .thenReturn(cached);

            assertThat(roleService.allow(List.of(2, 5), "joker-box", "/role/info")).isTrue();
            assertThat(roleService.allow(List.of(2, 4), "joker-box", "/role/info")).isFalse();
            verifyNoInteractions(apiPathMapper, roleMapper);
        }
    }

    @Nested
    @DisplayName("角色删除与销毁")
    class DeleteAndDestroyTests {

        @Test
        @DisplayName("系统内置角色（超管 1 与默认 2）禁止删除与销毁")
        void deleteAndDestroyShouldProtectSystemRoles() {
            assertThatThrownBy(() -> roleService.delete(RoleConstants.ROLE_ADMIN_ID))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("该角色为系统默认角色，不允许删除");

            assertThatThrownBy(() -> roleService.destroy(RoleConstants.ROLE_DEFAULT_ID))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("该角色为系统默认角色，不允许删除");

            verifyNoInteractions(roleMapper, cacheService);
        }

        @Test
        @DisplayName("安全删除角色时若仍有关联用户或关联 API 应拒绝删除")
        void deleteShouldRejectWhenUsersOrApisStillBound() {
            RoleDO role = buildRole(3, "运营");
            when(roleMapper.selectById(3)).thenReturn(role);
            when(roleMapper.countActiveUsersByRoleId(3)).thenReturn(1L);

            assertThatThrownBy(() -> roleService.delete(3))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("角色仍有关联用户，请先解除关联");

            when(roleMapper.countActiveUsersByRoleId(3)).thenReturn(0L);
            when(roleMapper.countApiByRoleId(3)).thenReturn(2L);

            assertThatThrownBy(() -> roleService.delete(3))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("角色仍有关联API，请先解除关联");

            verify(roleMapper, never()).deleteById(any(Integer.class));
        }

        @Test
        @DisplayName("强制销毁角色应级联清理用户/API/菜单关联，并清理角色、菜单与接口鉴权缓存")
        void destroyShouldCascadeDeleteRelationsAndEvictCaches() {
            when(roleMapper.selectById(3)).thenReturn(buildRole(3, "运营"));

            roleService.destroy(3);

            verify(roleMapper).deleteUserRoleByRoleId(3);
            verify(roleMapper).deleteRoleApiRelation(3);
            verify(roleMapper).deleteRoleMenuRelation(3);
            verify(roleMapper).deleteById(3);
            verify(cacheService).delete(RoleConstants.ALL_ROLES);
            verify(cacheService).hDelete(MenuConstants.ROLE_MENUS.prefix(), "3");
            verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
        }
    }

    @Nested
    @DisplayName("角色权限保存（save）")
    class SaveTests {

        @Test
        @DisplayName("保存超管角色（ID=1）时不应覆写其 API 与菜单关联表")
        void saveShouldNotOverwriteRelationsForAdminRole() {
            RoleDO admin = buildRole(RoleConstants.ROLE_ADMIN_ID, "超级管理员");
            admin.setAdmin("1");
            when(roleMapper.selectById(RoleConstants.ROLE_ADMIN_ID)).thenReturn(admin);

            RoleUpdateDTO roleDto = new RoleUpdateDTO();
            roleDto.setId(RoleConstants.ROLE_ADMIN_ID);
            roleDto.setName("超级管理员");
            RoleSaveDTO saveDto = new RoleSaveDTO();
            saveDto.setRole(roleDto);

            roleService.save(saveDto);

            verify(roleMapper, never()).deleteRoleApiRelation(any());
            verify(roleMapper, never()).deleteRoleMenuRelation(any());
        }

        @Test
        @DisplayName("保存普通角色权限树时应过滤 roleBind=false，兼容 roleBind=true 与 null，并清理缓存")
        void saveShouldFilterRoleBindFalseAndEvictCaches() {
            RoleDO role = buildRole(3, "运营");
            when(roleMapper.selectById(3)).thenReturn(role);

            ApiPathBindVO bound = new ApiPathBindVO();
            bound.setPath("/user/userInfo");
            bound.setRoleBind(true);

            ApiPathBindVO selectedOnlyCompat = new ApiPathBindVO();
            selectedOnlyCompat.setPath("/org/getOrgTree");
            selectedOnlyCompat.setRoleBind(null);

            ApiPathBindVO unbound = new ApiPathBindVO();
            unbound.setPath("/user/delete");
            unbound.setRoleBind(false);

            ApiPathGroupVO group = new ApiPathGroupVO("系统管理", List.of(bound, selectedOnlyCompat, unbound));
            ApiPathServerTreeVO serverTree = new ApiPathServerTreeVO("joker-box", List.of(group));

            RoleUpdateDTO roleDto = new RoleUpdateDTO();
            roleDto.setId(3);
            RoleSaveDTO saveDto = new RoleSaveDTO();
            saveDto.setRole(roleDto);
            saveDto.setApiPathTree(List.of(serverTree));
            saveDto.setMenuChoose(List.of(10, 11));

            // when
            roleService.save(saveDto);

            // then
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<Map<String, String>>> apiCaptor = ArgumentCaptor.forClass(List.class);
            verify(roleMapper).deleteRoleApiRelation(3);
            verify(roleMapper).insertRoleApiRelation(eq(3), apiCaptor.capture(), any(LocalDateTime.class));
            assertThat(apiCaptor.getValue())
                    .extracting(m -> m.get("apiPath"))
                    .containsExactly("/user/userInfo", "/org/getOrgTree");

            verify(roleMapper).deleteRoleMenuRelation(3);
            verify(roleMapper).insertRoleMenuRelation(eq(3), eq(List.of(10, 11)), any(LocalDateTime.class));
            verify(cacheService).delete(RoleConstants.ALL_ROLES);
            verify(cacheService).hDelete(MenuConstants.ROLE_MENUS.prefix(), "3");
            verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
        }
    }

    @Nested
    @DisplayName("角色新增复制、查询与缓存选择器")
    class AddAndQueryTests {

        @Test
        @DisplayName("新增角色传入 withRole 时应复制来源角色的菜单与 API 权限并清理缓存")
        void addWithSourceRoleShouldCopyMenusAndApis() {
            when(roleMapper.selectCount(any())).thenReturn(0L);
            doAnswer(inv -> {
                RoleDO r = inv.getArgument(0);
                r.setId(9);
                return 1;
            }).when(roleMapper).insert(any(RoleDO.class));

            RoleDO sourceRole = buildRole(2, "默认角色");
            when(roleMapper.selectById(2)).thenReturn(sourceRole);

            MenuDO menu = new MenuDO();
            menu.setId(100);
            when(menuMapper.queryAllByAuth(List.of(2), false)).thenReturn(List.of(menu));

            ApiPathDO api = new ApiPathDO();
            api.setServer("joker-box");
            api.setPath("/user/userInfo");
            when(apiPathMapper.selectAllByRoleId(2)).thenReturn(List.of(api));

            RoleVO created = roleService.add("  审核员  ", 2);

            assertThat(created.getId()).isEqualTo(9);
            assertThat(created.getName()).isEqualTo("审核员");
            verify(roleMapper).insertRoleMenuRelation(eq(9), eq(List.of(100)), any(LocalDateTime.class));
            verify(roleMapper).insertRoleApiRelation(eq(9), any(), any(LocalDateTime.class));
            verify(cacheService).delete(RoleConstants.ALL_ROLES);
            verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
        }

        @Test
        @DisplayName("新增角色重名或名称为空应报错")
        void addShouldRejectBlankOrDuplicateName() {
            assertThatThrownBy(() -> roleService.add("  ", null))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("角色名称不能为空");

            when(roleMapper.selectCount(any())).thenReturn(1L);
            assertThatThrownBy(() -> roleService.add("运营", null))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("角色名称已存在");
        }

        @Test
        @DisplayName("分页、详情、API权限树、选择器与按ID查角色列表应正确返回")
        void queryPageInfoTreeSelectorAndListByIdsShouldWork() {
            RoleVO vo = new RoleVO();
            vo.setId(2);
            vo.setName("默认角色");
            Page<RoleVO> mpPage = new Page<>(1, 10, 1);
            mpPage.setRecords(List.of(vo));
            when(roleMapper.selectRolePage(any(IPage.class), any())).thenReturn(mpPage);
            PageResult<RoleVO> page = roleService.queryPage(null);
            assertThat(page.getTotal()).isEqualTo(1L);

            when(roleMapper.selectById(2)).thenReturn(buildRole(2, "默认角色"));
            assertThat(roleService.info(2).getName()).isEqualTo("默认角色");

            when(apiPathMapper.selectServers()).thenReturn(List.of("joker-box"));
            when(apiPathMapper.selectGroups("joker-box")).thenReturn(List.of("用户管理"));
            when(apiPathMapper.selectListByRoleId(2, "joker-box", "用户管理")).thenReturn(List.of(new ApiPathBindVO()));
            assertThat(roleService.apiPathTree(2)).hasSize(1);

            when(roleMapper.selectList(any())).thenReturn(List.of(buildRole(1, "超管"), buildRole(2, "默认角色")));
            when(cacheService.getListOrLoad(eq(RoleConstants.ALL_ROLES), eq(RoleVO.class), any()))
                    .thenAnswer(inv -> {
                        Supplier<List<RoleVO>> loader = inv.getArgument(2);
                        return loader.get();
                    });

            List<SelectOption> options = roleService.selector();
            List<RoleVO> byIds = roleService.listByIds(List.of(2));
            assertThat(options).hasSize(2);
            assertThat(byIds).extracting(RoleVO::getId).containsExactly(2);
            assertThat(roleService.listByIds(Collections.emptyList())).isEmpty();
        }
    }

    private static RoleDO buildRole(Integer id, String name) {
        RoleDO role = new RoleDO();
        role.setId(id);
        role.setName(name);
        role.setAdmin("0");
        return role;
    }

}
