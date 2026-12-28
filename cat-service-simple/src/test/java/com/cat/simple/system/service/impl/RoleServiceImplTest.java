package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.constant.PermissionConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.mapper.PermissionMapper;
import com.cat.simple.system.mapper.RoleMapper;
import com.cat.simple.system.model.dto.RoleSaveDTO;
import com.cat.simple.system.model.dto.RoleUpdateDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.entity.PermissionDO;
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
 * RoleServiceImpl L1 纯单元测试：覆盖 6 步鉴权裁决、防 404 缓存膨胀、builtIn/permissionReadonly、自动补齐 ROLE 祖先与清缓存。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RoleServiceImpl 角色服务单元测试")
class RoleServiceImplTest {

    @Mock
    private RoleMapper roleMapper;
    @Mock
    private ApiPathMapper apiPathMapper;
    @Mock
    private PermissionMapper permissionMapper;
    @Mock
    private CacheService cacheService;

    @InjectMocks
    private RoleServiceImpl roleService;

    @Nested
    @DisplayName("接口权限裁决（allow）")
    class AllowTests {

        @Test
        @DisplayName("内部超管（userId=1 或 roleId=1）应直接放行；普通子管理员（admin=true 非超管）不跳过裁决")
        void allowShouldShortCircuitForSuperAdminOnly() {
            LoginUser superByUserId = TestSecuritySupport.user(1, "admin", "超管", List.of(), List.of(), true);
            assertThat(roleService.allow(superByUserId, "joker-box", "/any/unregistered")).isTrue();
            assertThat(roleService.allow(List.of(RoleConstants.ROLE_ADMIN_ID), "joker-box", "/user/delete")).isTrue();
            verifyNoInteractions(cacheService, apiPathMapper, roleMapper);

            LoginUser subAdmin = TestSecuritySupport.user(10, "ops", "运营", List.of(3), List.of(), true);
            String hashKey = RoleConstants.API_PATH_AUTH.prefix();
            when(cacheService.hGet(hashKey, "joker-box:/user/delete", RoleServiceImpl.ApiPathPermissionCache.class))
                    .thenReturn(new RoleServiceImpl.ApiPathPermissionCache(false, false, false, Set.of(5)));
            assertThat(roleService.allow(subAdmin, "joker-box", "/user/delete")).isFalse();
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
        @DisplayName("动态白名单路径应放行（即使匿名），回源后写入缓存并补设 TTL")
        void allowShouldPermitWhitelistPathAndSetHashTtl() {
            String hashKey = RoleConstants.API_PATH_AUTH.prefix();
            ApiPathDO apiPath = new ApiPathDO();
            apiPath.setServer("joker-box");
            apiPath.setPath("/public/ping");
            apiPath.setWhiteList("1");

            when(cacheService.hGet(hashKey, "joker-box:/public/ping", RoleServiceImpl.ApiPathPermissionCache.class))
                    .thenReturn(null);
            when(apiPathMapper.selectOne(any())).thenReturn(apiPath);
            when(permissionMapper.selectPermissionIdsByApiPath("joker-box", "/public/ping")).thenReturn(List.of());
            when(cacheService.getExpire(hashKey)).thenReturn(-1L);

            boolean allowed = roleService.allow(Collections.emptyList(), "joker-box", "/public/ping");

            assertThat(allowed).isTrue();
            verify(cacheService).hSet(eq(hashKey), eq("joker-box:/public/ping"), any(RoleServiceImpl.ApiPathPermissionCache.class));
            verify(cacheService).expire(hashKey, RoleConstants.API_PATH_AUTH.ttl());
        }

        @Test
        @DisplayName("ADMIN LOGIN 绑定的 API 仅放行 admin=true 用户，纯前台普通登录用户拦截；祖先停用应屏蔽子操作 API")
        void allowShouldDistinguishAdminLoginAndRespectDisabledAncestor() {
            String hashKey = RoleConstants.API_PATH_AUTH.prefix();
            RoleServiceImpl.ApiPathPermissionCache adminLoginCache =
                    new RoleServiceImpl.ApiPathPermissionCache(false, false, true, Set.of());
            when(cacheService.hGet(hashKey, "joker-box:/stat/overview", RoleServiceImpl.ApiPathPermissionCache.class))
                    .thenReturn(adminLoginCache);

            LoginUser normalFront = TestSecuritySupport.defaultUser();
            LoginUser subAdmin = TestSecuritySupport.user(10, "ops", "运营", List.of(3), List.of(), true);
            assertThat(roleService.allow((LoginUser) null, "joker-box", "/stat/overview")).isFalse();
            assertThat(roleService.allow(normalFront, "joker-box", "/stat/overview")).isFalse();
            assertThat(roleService.allow(subAdmin, "joker-box", "/stat/overview")).isTrue();

            // 祖先停用屏蔽子操作绑定 API
            ApiPathDO apiPath = new ApiPathDO();
            apiPath.setServer("joker-box");
            apiPath.setPath("/user/add");
            apiPath.setWhiteList("0");
            PermissionDO disabledParent = perm(1, 0, "ADMIN", "MENU", "ROLE", "0");
            PermissionDO enabledBtn = perm(11, 1, "ADMIN", "ACTION", "ROLE", "1");

            when(cacheService.hGet(hashKey, "joker-box:/user/add", RoleServiceImpl.ApiPathPermissionCache.class))
                    .thenReturn(null);
            when(apiPathMapper.selectOne(any())).thenReturn(apiPath);
            when(permissionMapper.selectPermissionIdsByApiPath("joker-box", "/user/add")).thenReturn(List.of(11));
            when(cacheService.getListOrLoad(eq(PermissionConstants.ALL_PERMISSIONS), eq(PermissionDO.class), any()))
                    .thenReturn(List.of(disabledParent, enabledBtn));
            when(roleMapper.selectRoleIdsByDirectApiPath("joker-box", "/user/add")).thenReturn(List.of());

            assertThat(roleService.allow(subAdmin, "joker-box", "/user/add")).isFalse();
            verify(roleMapper, never()).selectRoleIdsByPermissionIds(any());

            // DIR 节点即使误绑 API，鉴权时也应跳过不生效
            ApiPathDO dirApi = new ApiPathDO();
            dirApi.setServer("joker-box");
            dirApi.setPath("/dir/ghost");
            dirApi.setWhiteList("0");
            PermissionDO dirNode = perm(20, 0, "ADMIN", "DIR", "ROLE", "1");
            when(cacheService.hGet(hashKey, "joker-box:/dir/ghost", RoleServiceImpl.ApiPathPermissionCache.class))
                    .thenReturn(null);
            when(apiPathMapper.selectOne(any())).thenReturn(dirApi);
            when(permissionMapper.selectPermissionIdsByApiPath("joker-box", "/dir/ghost")).thenReturn(List.of(20));
            when(cacheService.getListOrLoad(eq(PermissionConstants.ALL_PERMISSIONS), eq(PermissionDO.class), any()))
                    .thenReturn(List.of(dirNode));
            assertThat(roleService.allow(subAdmin, "joker-box", "/dir/ghost")).isFalse();
        }

        @Test
        @DisplayName("命中鉴权缓存时应按 allowedRoleIds 与 loginAccess 裁决，不触发数据库查询")
        void allowShouldDecideFromCachedPermissionWithoutDbHit() {
            String hashKey = RoleConstants.API_PATH_AUTH.prefix();
            RoleServiceImpl.ApiPathPermissionCache cached =
                    new RoleServiceImpl.ApiPathPermissionCache(false, false, false, Set.of(3, 5));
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
        @DisplayName("强制销毁角色应级联清理用户/API/权限关联，并清理角色、权限与接口鉴权缓存")
        void destroyShouldCascadeDeleteRelationsAndEvictCaches() {
            when(roleMapper.selectById(3)).thenReturn(buildRole(3, "运营"));

            roleService.destroy(3);

            verify(roleMapper).deleteUserRoleByRoleId(3);
            verify(roleMapper).deleteRoleApiRelation(3);
            verify(roleMapper).deleteRolePermissionRelation(3);
            verify(roleMapper).deleteById(3);
            verify(cacheService).delete(RoleConstants.ALL_ROLES);
            verify(cacheService).hDelete(PermissionConstants.ROLE_PERMISSIONS.prefix(), "3");
            verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
        }
    }

    @Nested
    @DisplayName("角色权限保存（save）")
    class SaveTests {

        @Test
        @DisplayName("保存 permissionReadonly 角色（ID=1）允许改名，但应静默忽略 admin/apiPathTree/permissionIds 覆写")
        void saveShouldAllowRenameButIgnorePermissionOverwriteForAdminRole() {
            RoleDO admin = buildRole(RoleConstants.ROLE_ADMIN_ID, "超级管理员");
            admin.setAdmin("1");
            when(roleMapper.selectById(RoleConstants.ROLE_ADMIN_ID)).thenReturn(admin);
            when(roleMapper.selectCount(any())).thenReturn(0L);

            RoleUpdateDTO roleDto = new RoleUpdateDTO();
            roleDto.setId(RoleConstants.ROLE_ADMIN_ID);
            roleDto.setName("系统超管");
            roleDto.setAdmin("0"); // 应被忽略
            RoleSaveDTO saveDto = new RoleSaveDTO();
            saveDto.setRole(roleDto);
            saveDto.setPermissionIds(List.of(10));

            roleService.save(saveDto);

            ArgumentCaptor<RoleDO> captor = ArgumentCaptor.forClass(RoleDO.class);
            verify(roleMapper).updateById(captor.capture());
            assertThat(captor.getValue().getName()).isEqualTo("系统超管");
            assertThat(captor.getValue().getAdmin()).isEqualTo("1");
            verify(roleMapper, never()).deleteRoleApiRelation(any());
            verify(roleMapper, never()).deleteRolePermissionRelation(any());
            verify(cacheService).delete(RoleConstants.ALL_ROLES);
        }

        @Test
        @DisplayName("保存普通角色应过滤 PUBLIC/LOGIN 节点、自动补齐 ROLE 祖先链、过滤 roleBind=false 并清缓存")
        void saveShouldFilterNonRoleCompleteAncestorsAndEvictCaches() {
            RoleDO role = buildRole(3, "运营");
            when(roleMapper.selectById(3)).thenReturn(role);

            PermissionDO dir = perm(1, 0, "ADMIN", "DIR", "ROLE", "1");
            PermissionDO menu = perm(10, 1, "ADMIN", "MENU", "ROLE", "1");
            PermissionDO btn = perm(11, 10, "ADMIN", "ACTION", "ROLE", "1");
            PermissionDO loginMenu = perm(20, 0, "FRONT", "MENU", "LOGIN", "1");
            when(permissionMapper.selectAllOrdered()).thenReturn(List.of(dir, menu, btn, loginMenu));

            ApiPathBindVO bound = new ApiPathBindVO();
            bound.setPath("/user/userInfo");
            bound.setRoleBind(true);
            ApiPathBindVO selectedOnlyCompat = new ApiPathBindVO();
            selectedOnlyCompat.setPath("/org/getOrgTree");
            selectedOnlyCompat.setRoleBind(null);
            ApiPathBindVO unbound = new ApiPathBindVO();
            unbound.setPath("/user/delete");
            unbound.setRoleBind(false);

            ApiPathServerTreeVO serverTree = new ApiPathServerTreeVO(
                    "joker-box", List.of(new ApiPathGroupVO("系统管理", List.of(bound, selectedOnlyCompat, unbound))));

            RoleUpdateDTO roleDto = new RoleUpdateDTO();
            roleDto.setId(3);
            RoleSaveDTO saveDto = new RoleSaveDTO();
            saveDto.setRole(roleDto);
            saveDto.setApiPathTree(List.of(serverTree));
            saveDto.setPermissionIds(List.of(11, 20)); // 仅传 btn(11) 和 LOGIN(20)

            roleService.save(saveDto);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<Map<String, String>>> apiCaptor = ArgumentCaptor.forClass(List.class);
            verify(roleMapper).deleteRoleApiRelation(3);
            verify(roleMapper).insertRoleApiRelation(eq(3), apiCaptor.capture(), any(LocalDateTime.class));
            assertThat(apiCaptor.getValue())
                    .extracting(m -> m.get("apiPath"))
                    .containsExactly("/user/userInfo", "/org/getOrgTree");

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<Integer>> permCaptor = ArgumentCaptor.forClass(List.class);
            verify(roleMapper).deleteRolePermissionRelation(3);
            verify(roleMapper).insertRolePermissionRelation(eq(3), permCaptor.capture(), any(LocalDateTime.class));
            assertThat(permCaptor.getValue()).containsExactlyInAnyOrder(1, 10, 11);

            verify(cacheService).delete(RoleConstants.ALL_ROLES);
            verify(cacheService).hDelete(PermissionConstants.ROLE_PERMISSIONS.prefix(), "3");
            verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
        }
    }

    @Nested
    @DisplayName("角色新增复制、查询与缓存选择器")
    class AddAndQueryTests {

        @Test
        @DisplayName("新增角色传入 withRole 时应复制来源角色的权限节点（含祖先补齐）与 API 权限并清理缓存")
        void addWithSourceRoleShouldCopyPermissionsAndApis() {
            when(roleMapper.selectCount(any())).thenReturn(0L);
            doAnswer(inv -> {
                RoleDO r = inv.getArgument(0);
                r.setId(9);
                return 1;
            }).when(roleMapper).insert(any(RoleDO.class));

            when(roleMapper.selectById(2)).thenReturn(buildRole(2, "默认角色"));
            when(permissionMapper.selectAllOrdered()).thenReturn(List.of(perm(100, 0, "ADMIN", "MENU", "ROLE", "1")));
            when(permissionMapper.selectPermissionIdsByRoleId(2)).thenReturn(List.of(100));

            ApiPathDO api = new ApiPathDO();
            api.setServer("joker-box");
            api.setPath("/user/userInfo");
            when(apiPathMapper.selectAllByRoleId(2)).thenReturn(List.of(api));

            RoleVO created = roleService.add("  审核员  ", 2);

            assertThat(created.getId()).isEqualTo(9);
            assertThat(created.getName()).isEqualTo("审核员");
            assertThat(created.isBuiltIn()).isFalse();
            assertThat(created.isPermissionReadonly()).isFalse();
            verify(roleMapper).insertRolePermissionRelation(eq(9), eq(List.of(100)), any(LocalDateTime.class));
            verify(roleMapper).insertRoleApiRelation(eq(9), any(), any(LocalDateTime.class));
            verify(cacheService).delete(RoleConstants.ALL_ROLES);
            verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
        }

        @Test
        @DisplayName("分页、详情应回填 builtIn 与 permissionReadonly；API权限树、选择器与按ID查询应正确返回")
        void queryPageInfoTreeSelectorAndListByIdsShouldWork() {
            RoleVO v1 = new RoleVO();
            v1.setId(1);
            RoleVO v2 = new RoleVO();
            v2.setId(2);
            RoleVO v3 = new RoleVO();
            v3.setId(3);
            Page<RoleVO> mpPage = new Page<>(1, 10, 3);
            mpPage.setRecords(List.of(v1, v2, v3));
            when(roleMapper.selectRolePage(any(IPage.class), any())).thenReturn(mpPage);

            PageResult<RoleVO> page = roleService.queryPage(null);
            assertThat(page.getTotal()).isEqualTo(3L);
            assertThat(page.getRecords().get(0).isBuiltIn()).isTrue();
            assertThat(page.getRecords().get(0).isPermissionReadonly()).isTrue();
            assertThat(page.getRecords().get(1).isBuiltIn()).isTrue();
            assertThat(page.getRecords().get(1).isPermissionReadonly()).isFalse();
            assertThat(page.getRecords().get(2).isBuiltIn()).isFalse();
            assertThat(page.getRecords().get(2).isPermissionReadonly()).isFalse();

            when(roleMapper.selectById(2)).thenReturn(buildRole(2, "默认角色"));
            RoleVO info2 = roleService.info(2);
            assertThat(info2.getName()).isEqualTo("默认角色");
            assertThat(info2.isBuiltIn()).isTrue();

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

    private static PermissionDO perm(Integer id, Integer parentId, String scope, String type, String accessMode, String status) {
        PermissionDO p = new PermissionDO();
        p.setId(id);
        p.setParentId(parentId);
        p.setScope(scope);
        p.setType(type);
        p.setAccessMode(accessMode);
        p.setStatus(status);
        return p;
    }

}
