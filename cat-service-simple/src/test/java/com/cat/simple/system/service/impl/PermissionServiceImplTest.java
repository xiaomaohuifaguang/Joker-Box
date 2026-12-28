package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.constant.PermissionConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.mapper.PermissionMapper;
import com.cat.simple.system.model.dto.PermissionBatchSortDTO;
import com.cat.simple.system.model.dto.PermissionCreateDTO;
import com.cat.simple.system.model.dto.PermissionQueryDTO;
import com.cat.simple.system.model.dto.PermissionSaveDTO;
import com.cat.simple.system.model.dto.PermissionUpdateDTO;
import com.cat.simple.system.model.entity.PermissionDO;
import com.cat.simple.system.model.vo.ApiPathBindVO;
import com.cat.simple.system.model.vo.ApiPathGroupVO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.PermissionNavTreeVO;
import com.cat.simple.system.model.vo.PermissionRouteVO;
import com.cat.simple.system.model.vo.PermissionTreeVO;
import com.cat.simple.system.model.vo.RolePermissionChooseVO;
import com.cat.simple.system.model.vo.UserAccessVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
import static org.mockito.Mockito.when;

/**
 * PermissionServiceImpl L1 纯单元测试：覆盖四类节点约束、跨端/防成环、运行期停用推导、batchSort、myAccess、roleChoose 与 hasCode。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PermissionServiceImpl 统一权限服务单元测试")
class PermissionServiceImplTest {

    @Mock
    private PermissionMapper permissionMapper;
    @Mock
    private ApiPathMapper apiPathMapper;
    @Mock
    private CacheService cacheService;

    @InjectMocks
    private PermissionServiceImpl permissionService;

    @BeforeAll
    static void initLambdaCache() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), PermissionDO.class);
    }

    @AfterEach
    void tearDown() {
        TestSecuritySupport.clear();
    }

    @Nested
    @DisplayName("新增、修改与保存约束")
    class CreateUpdateSaveTests {

        @Test
        @DisplayName("ADMIN 端禁配 PUBLIC、根节点与 DIR 禁挂 ACTION、ACTION 必填 code 且强制清空 path")
        void addShouldEnforceConstraintsAndNormalizeFields() {
            // ADMIN 禁配 PUBLIC
            PermissionCreateDTO adminPublic = new PermissionCreateDTO();
            adminPublic.setScope("ADMIN");
            adminPublic.setType("MENU");
            adminPublic.setName("公开菜单");
            adminPublic.setPath("/console/public");
            adminPublic.setAccessMode("PUBLIC");
            assertThatThrownBy(() -> permissionService.add(adminPublic))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("后台管理端禁止配置匿名公开（PUBLIC）访问策略");

            // 根节点禁挂 ACTION
            PermissionCreateDTO rootBtn = new PermissionCreateDTO();
            rootBtn.setScope("ADMIN");
            rootBtn.setParentId(0);
            rootBtn.setType("ACTION");
            rootBtn.setName("孤立操作");
            rootBtn.setCode("system:x:add");
            assertThatThrownBy(() -> permissionService.add(rootBtn))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("操作节点不允许挂载在根节点下");

            // DIR 下禁挂 ACTION
            when(permissionMapper.selectById(1)).thenReturn(perm(1, 0, "ADMIN", "DIR", "系统", null, null, "ROLE", "1", 1));
            PermissionCreateDTO dirBtn = new PermissionCreateDTO();
            dirBtn.setParentId(1);
            dirBtn.setType("ACTION");
            dirBtn.setName("目录下操作");
            dirBtn.setCode("system:dir:add");
            assertThatThrownBy(() -> permissionService.add(dirBtn))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("目录下不允许直接挂载操作节点");

            // 正常在 ROUTE 下新增 ACTION，自动继承 parent.scope=ADMIN，强制清空 path 与 activeMenu
            when(permissionMapper.selectById(3)).thenReturn(perm(3, 2, "ADMIN", "ROUTE", "设计器", null, "/console/design", "ROLE", "1", 1));
            when(permissionMapper.selectCount(any())).thenReturn(0L);
            TestSecuritySupport.setCurrentUser(TestSecuritySupport.adminUser());
            doAnswer(inv -> {
                PermissionDO entity = inv.getArgument(0);
                entity.setId(31);
                return 1;
            }).when(permissionMapper).insert(any(PermissionDO.class));

            PermissionCreateDTO routeBtn = new PermissionCreateDTO();
            routeBtn.setParentId(3);
            routeBtn.setScope("FRONT"); // 应被父节点 ADMIN 覆盖
            routeBtn.setType("ACTION");
            routeBtn.setName("发布");
            routeBtn.setCode("  form:design:publish  ");
            routeBtn.setPath("/should/be/cleared");
            routeBtn.setActiveMenu("/should/be/cleared");

            Integer id = permissionService.add(routeBtn);

            assertThat(id).isEqualTo(31);
            ArgumentCaptor<PermissionDO> captor = ArgumentCaptor.forClass(PermissionDO.class);
            verify(permissionMapper).insert(captor.capture());
            PermissionDO inserted = captor.getValue();
            assertThat(inserted.getScope()).isEqualTo("ADMIN");
            assertThat(inserted.getCode()).isEqualTo("form:design:publish");
            assertThat(inserted.getPath()).isNull();
            assertThat(inserted.getActiveMenu()).isNull();
            assertThat(inserted.getCreateBy()).isEqualTo(1);
            verify(cacheService).delete(PermissionConstants.ALL_PERMISSIONS);
            verify(cacheService).delete(PermissionConstants.ROLE_PERMISSIONS);
            verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
        }

        @Test
        @DisplayName("修改节点应拦截跨端移动、成环、有子节点改为 ACTION 与跨端变更 scope")
        void updateShouldRejectCrossScopeCycleAndIllegalTypeChange() {
            PermissionDO node10 = perm(10, 0, "ADMIN", "MENU", "用户", null, "/console/user", "ROLE", "1", 1);
            PermissionDO node20 = perm(20, 10, "ADMIN", "ROUTE", "详情", null, "/console/user/detail", "ROLE", "1", 1);
            PermissionDO frontNode = perm(99, 0, "FRONT", "DIR", "前台", null, null, "PUBLIC", "1", 1);
            when(permissionMapper.selectById(10)).thenReturn(node10);

            // 跨端改 scope
            PermissionUpdateDTO changeScope = updateDto(10, 0, "FRONT", "MENU", "用户", "/console/user");
            assertThatThrownBy(() -> permissionService.update(changeScope))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("不允许修改权限节点所属端");

            // 跨端移动父节点
            when(permissionMapper.selectById(99)).thenReturn(frontNode);
            PermissionUpdateDTO crossParent = updateDto(10, 99, "ADMIN", "MENU", "用户", "/console/user");
            assertThatThrownBy(() -> permissionService.update(crossParent))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("不允许跨端移动权限节点");

            // 成环移动
            when(permissionMapper.selectById(20)).thenReturn(node20);
            PermissionUpdateDTO cycle = updateDto(10, 20, "ADMIN", "MENU", "用户", "/console/user");
            assertThatThrownBy(() -> permissionService.update(cycle))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("不能将父节点设置为自身的下级节点");

            // 有子节点改为 ACTION（挂载在父目录 1 下，先通过父子类型校验再触发子节点存在保护）
            when(permissionMapper.selectById(10)).thenReturn(perm(10, 1, "ADMIN", "MENU", "用户", null, "/console/user", "ROLE", "1", 1));
            when(permissionMapper.selectById(2)).thenReturn(perm(2, 1, "ADMIN", "MENU", "父菜单", null, "/console/parent", "ROLE", "1", 1));
            when(permissionMapper.selectList(any())).thenReturn(List.of(node20));
            PermissionUpdateDTO toAction = updateDto(10, 2, "ADMIN", "ACTION", "用户", null);
            toAction.setCode("system:user:act");
            assertThatThrownBy(() -> permissionService.update(toAction))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("该节点下存在子节点，不能改为操作类型");

            // 改为 DIR 时应自动清理历史 cat_permission_api 绑定，避免残留幽灵接口权限
            when(permissionMapper.selectList(any())).thenReturn(List.of());
            PermissionUpdateDTO toDir = updateDto(10, 0, "ADMIN", "DIR", "用户目录", null);
            permissionService.update(toDir);
            verify(permissionMapper).deletePermissionApiByPermissionIds(List.of(10));
        }

        @Test
        @DisplayName("save 保存 DIR 节点若绑定了 API 应拒绝；保存 ACTION 节点应过滤 roleBind=false 并清缓存")
        void saveShouldRejectApiOnDirAndSaveApiOnAction() {
            PermissionDO dir = perm(1, 0, "ADMIN", "DIR", "系统", null, null, "ROLE", "1", 1);
            PermissionDO btn = perm(11, 2, "ADMIN", "ACTION", "新增", "system:user:add", null, "ROLE", "1", 1);
            when(permissionMapper.selectById(1)).thenReturn(dir);
            when(permissionMapper.selectById(11)).thenReturn(btn);
            when(permissionMapper.selectList(any())).thenReturn(List.of());
            when(permissionMapper.selectCount(any())).thenReturn(0L);

            ApiPathBindVO keep = new ApiPathBindVO();
            keep.setPath("/user/add");
            keep.setRoleBind(true);
            ApiPathBindVO skip = new ApiPathBindVO();
            skip.setPath("/user/delete");
            skip.setRoleBind(false);
            List<ApiPathServerTreeVO> apiTree = List.of(
                    new ApiPathServerTreeVO("joker-box", List.of(new ApiPathGroupVO("用户", List.of(keep, skip)))));

            PermissionSaveDTO dirSave = new PermissionSaveDTO();
            dirSave.setPermission(updateDto(1, 0, "ADMIN", "DIR", "系统", null));
            dirSave.setApiPathTree(apiTree);
            assertThatThrownBy(() -> permissionService.save(dirSave))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("目录节点不允许绑定 API 路径");

            PermissionSaveDTO btnSave = new PermissionSaveDTO();
            PermissionUpdateDTO btnDto = updateDto(11, 2, "ADMIN", "ACTION", "新增", null);
            btnDto.setCode("system:user:add");
            btnSave.setPermission(btnDto);
            btnSave.setApiPathTree(apiTree);
            when(permissionMapper.selectById(2)).thenReturn(perm(2, 1, "ADMIN", "MENU", "用户", null, "/console/user", "ROLE", "1", 1));

            permissionService.save(btnSave);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<Map<String, String>>> captor = ArgumentCaptor.forClass(List.class);
            verify(permissionMapper).deletePermissionApiByPermissionIds(List.of(11));
            verify(permissionMapper).insertPermissionApiRelation(eq(11), captor.capture(), any(LocalDateTime.class));
            verify(permissionMapper).update(eq(null), any());
            assertThat(captor.getValue()).extracting(m -> m.get("apiPath")).containsExactly("/user/add");
            verify(cacheService).delete(PermissionConstants.ALL_PERMISSIONS);
            verify(cacheService).delete(PermissionConstants.ROLE_PERMISSIONS);
            verify(cacheService).delete(RoleConstants.API_PATH_AUTH);
        }

        @Test
        @DisplayName("update 清空可空字段（null 或空白串）应通过 lambdaUpdate 显式写入 null（避免保留旧值或 updateById 吞空值）")
        void updateShouldPersistNullActiveMenuViaLambdaUpdate() {
            PermissionDO route = perm(30, 0, "ADMIN", "ROUTE", "设计器", "old:code", "/console/design", "ROLE", "1", 1);
            route.setActiveMenu("/console/form");
            route.setIcon("Settings");
            route.setDescription("旧描述");
            when(permissionMapper.selectById(30)).thenReturn(route);
            when(permissionMapper.selectList(any())).thenReturn(List.of());
            when(permissionMapper.selectCount(any())).thenReturn(0L);

            PermissionUpdateDTO dto = updateDto(30, 0, "ADMIN", "ROUTE", "设计器", "/console/design");
            dto.setCode(null);
            dto.setActiveMenu(null);
            dto.setIcon(null);
            dto.setDescription("   ");

            permissionService.update(dto);

            verify(permissionMapper).update(eq(null), any());
            verify(permissionMapper, never()).updateById(any(PermissionDO.class));
            assertThat(route.getCode()).isNull();
            assertThat(route.getActiveMenu()).isNull();
            assertThat(route.getIcon()).isNull();
            assertThat(route.getDescription()).isNull();
            verify(cacheService).delete(PermissionConstants.ALL_PERMISSIONS);
        }
    }

    @Nested
    @DisplayName("batchSort、toggleStatus、remove 与详情/分页/API树")
    class SortStatusRemoveTests {

        @Test
        @DisplayName("batchSort 应拦截成环/跨端/非法层级，合法时批量更新并仅清一次缓存")
        void batchSortShouldValidateTargetTreeAndUpdateOnce() {
            // 空列表拦截（DTO 层仅校验 @NotNull 以避免 OAS 3.1 minItems 降级）
            PermissionBatchSortDTO empty = new PermissionBatchSortDTO();
            empty.setItems(List.of());
            assertThatThrownBy(() -> permissionService.batchSort(empty))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("排序项不能为空");

            PermissionDO dir = perm(1, 0, "ADMIN", "DIR", "系统", null, null, "ROLE", "1", 1);
            PermissionDO menu = perm(2, 1, "ADMIN", "MENU", "用户", null, "/console/user", "ROLE", "1", 2);
            PermissionDO frontMenu = perm(9, 0, "FRONT", "MENU", "首页", null, "/", "PUBLIC", "1", 1);
            when(permissionMapper.selectAllOrdered()).thenReturn(List.of(dir, menu, frontMenu));

            // 互换形成环：1(DIR) -> 4(DIR), 4(DIR) -> 1(DIR)
            PermissionDO dir2 = perm(4, 1, "ADMIN", "DIR", "子目录", null, null, "ROLE", "1", 2);
            when(permissionMapper.selectAllOrdered()).thenReturn(List.of(dir, dir2, menu, frontMenu));
            PermissionBatchSortDTO cycle = new PermissionBatchSortDTO();
            cycle.setItems(List.of(sortItem(1, 4, 1), sortItem(4, 1, 2)));
            assertThatThrownBy(() -> permissionService.batchSort(cycle))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("不能将节点移动到自身或其下级节点中");

            // 跨端移动
            PermissionBatchSortDTO cross = new PermissionBatchSortDTO();
            cross.setItems(List.of(sortItem(2, 9, 1)));
            assertThatThrownBy(() -> permissionService.batchSort(cross))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("不允许跨端移动权限节点");

            // 合法同端重排
            PermissionBatchSortDTO valid = new PermissionBatchSortDTO();
            valid.setItems(List.of(sortItem(1, 0, 5), sortItem(2, 1, 1)));
            permissionService.batchSort(valid);

            verify(permissionMapper, org.mockito.Mockito.times(2)).updateById(any(PermissionDO.class));
            verify(cacheService, org.mockito.Mockito.times(1)).delete(PermissionConstants.ALL_PERMISSIONS);
            verify(cacheService, org.mockito.Mockito.times(1)).delete(PermissionConstants.ROLE_PERMISSIONS);
            verify(cacheService, org.mockito.Mockito.times(1)).delete(RoleConstants.API_PATH_AUTH);
        }

        @Test
        @DisplayName("toggleStatus 仅更新目标节点自身 status 并清缓存；非法 status 抛异常")
        void toggleStatusShouldUpdateSelfOnlyAndValidateStatus() {
            assertThatThrownBy(() -> permissionService.toggleStatus(1, "2"))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("状态只能为0或1");

            when(permissionMapper.selectById(1)).thenReturn(perm(1, 0, "ADMIN", "DIR", "系统", null, null, "ROLE", "1", 1));
            permissionService.toggleStatus(1, "0");

            ArgumentCaptor<PermissionDO> captor = ArgumentCaptor.forClass(PermissionDO.class);
            verify(permissionMapper).updateById(captor.capture());
            assertThat(captor.getValue().getId()).isEqualTo(1);
            assertThat(captor.getValue().getStatus()).isEqualTo("0");
            verify(cacheService).delete(PermissionConstants.ALL_PERMISSIONS);
        }

        @Test
        @DisplayName("remove 含非操作子节点拒删；仅含操作默认拒删，传 cascadeActions=true 级联删除并清缓存")
        void removeShouldGuardChildrenAndSupportCascadeActions() {
            when(permissionMapper.selectById(2)).thenReturn(perm(2, 1, "ADMIN", "MENU", "用户", null, "/console/user", "ROLE", "1", 1));
            PermissionDO subRoute = perm(3, 2, "ADMIN", "ROUTE", "详情", null, "/console/user/detail", "ROLE", "1", 1);
            when(permissionMapper.selectList(any())).thenReturn(List.of(subRoute));

            assertThatThrownBy(() -> permissionService.remove(2, true))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("该节点下仍存在子目录、菜单或路由，请先删除子节点");

            PermissionDO btn1 = perm(21, 2, "ADMIN", "ACTION", "新增", "system:user:add", null, "ROLE", "1", 1);
            when(permissionMapper.selectList(any())).thenReturn(List.of(btn1));

            assertThatThrownBy(() -> permissionService.remove(2, false))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessageContaining("1 个操作权限点");
            verify(permissionMapper, never()).deletePermissionApiByPermissionIds(any());

            permissionService.remove(2, true);
            verify(permissionMapper).deletePermissionApiByPermissionIds(List.of(2, 21));
            verify(permissionMapper).deleteRolePermissionByPermissionIds(List.of(2, 21));
            verify(permissionMapper).delete(any());
            verify(cacheService).delete(PermissionConstants.ALL_PERMISSIONS);
        }

        @Test
        @DisplayName("info、queryPage 与 apiPathTree 应正确委派并返回")
        void infoQueryPageAndApiPathTreeShouldWork() {
            when(permissionMapper.selectById(2)).thenReturn(perm(2, 1, "ADMIN", "MENU", "用户", null, "/console/user", "ROLE", "1", 1));
            assertThat(permissionService.info(2).getName()).isEqualTo("用户");

            Page<com.cat.simple.system.model.vo.PermissionVO> mpPage = new Page<>(1, 10, 1);
            when(permissionMapper.selectPermissionPage(any(IPage.class), any(PermissionQueryDTO.class))).thenReturn(mpPage);
            assertThat(permissionService.queryPage(null).getTotal()).isEqualTo(1L);

            when(apiPathMapper.selectServers()).thenReturn(List.of("joker-box"));
            when(apiPathMapper.selectGroups("joker-box")).thenReturn(List.of("权限管理"));
            when(apiPathMapper.selectListByPermissionId(2, "joker-box", "权限管理")).thenReturn(List.of(new ApiPathBindVO()));
            assertThat(permissionService.apiPathTree(2)).hasSize(1);
        }
    }

    @Nested
    @DisplayName("tree、roleChoose、myAccess 与 hasCode")
    class TreeAccessAndChooseTests {

        @Test
        @DisplayName("tree 应正确计算 effectiveEnabled 并在 includeDisabled=false 时过滤祖先停用子树")
        void treeShouldComputeEffectiveEnabledAndFilterDisabled() {
            PermissionDO enabledRoot = perm(1, 0, "ADMIN", "DIR", "启用目录", null, null, "ROLE", "1", 1);
            PermissionDO disabledRoot = perm(2, 0, "ADMIN", "DIR", "停用目录", null, null, "ROLE", "0", 2);
            PermissionDO childOfDisabled = perm(3, 2, "ADMIN", "MENU", "子节点", null, "/console/x", "ROLE", "1", 1);
            when(cacheService.getListOrLoad(eq(PermissionConstants.ALL_PERMISSIONS), eq(PermissionDO.class), any()))
                    .thenReturn(List.of(enabledRoot, disabledRoot, childOfDisabled));

            List<PermissionTreeVO> full = permissionService.tree("ADMIN", true);
            assertThat(full).hasSize(2);
            assertThat(full.get(0).isEffectiveEnabled()).isTrue();
            assertThat(full.get(1).isEffectiveEnabled()).isFalse();
            assertThat(full.get(1).getChildren().get(0).isEffectiveEnabled()).isFalse();

            List<PermissionTreeVO> enabledOnly = permissionService.tree("ADMIN", false);
            assertThat(enabledOnly).extracting(PermissionTreeVO::getId).containsExactly(1);
        }

        @Test
        @DisplayName("roleChoose 应对只读 0 操作场景独立回显 MENU，对 DIR 精确拆分全选/半选，跳过 PUBLIC/LOGIN")
        void roleChooseShouldHandleReadonlyMenuAndDirTriState() {
            PermissionDO dir1 = perm(1, 0, "ADMIN", "DIR", "系统", null, null, "ROLE", "1", 1);
            PermissionDO menuUser = perm(2, 1, "ADMIN", "MENU", "用户管理", null, "/console/user", "ROLE", "1", 1);
            PermissionDO btnAdd = perm(21, 2, "ADMIN", "ACTION", "新增", "system:user:add", null, "ROLE", "1", 1);
            PermissionDO menuRole = perm(3, 1, "ADMIN", "MENU", "角色管理", null, "/console/role", "ROLE", "1", 2);
            PermissionDO loginMenu = perm(4, 0, "ADMIN", "MENU", "仪表盘", null, "/console", "LOGIN", "1", 0);

            when(cacheService.getListOrLoad(eq(PermissionConstants.ALL_PERMISSIONS), eq(PermissionDO.class), any()))
                    .thenReturn(List.of(dir1, menuUser, btnAdd, menuRole, loginMenu));
            // 只读用户管理：仅授 menuUser(2) 和补齐的 dir1(1)，未授 btnAdd(21) 与 menuRole(3)
            when(permissionMapper.selectPermissionIdsByRoleId(5)).thenReturn(List.of(1, 2));

            RolePermissionChooseVO choose = permissionService.roleChoose(5, "ADMIN");
            assertThat(choose.getCheckedIds()).containsExactly(2);
            assertThat(choose.getHalfCheckedIds()).containsExactly(1);
        }

        @Test
        @DisplayName("myAccess 内部超管应全量下发已配置启用节点；纯前台/匿名访问 ADMIN 应返回空快照")
        void myAccessShouldReturnFullForSuperAdminAndEmptyForUnauthorizedAdminScope() {
            PermissionDO dir1 = perm(1, 0, "ADMIN", "DIR", "系统", null, null, "ROLE", "1", 1);
            PermissionDO emptyDir = perm(9, 0, "ADMIN", "DIR", "空目录", null, null, "ROLE", "1", 9);
            PermissionDO menu = perm(2, 1, "ADMIN", "MENU", "用户管理", null, "/console/user", "ROLE", "1", 1);
            menu.setDescription("管理用户");
            PermissionDO route = perm(3, 2, "ADMIN", "ROUTE", "设计器", null, "/console/design", "ROLE", "1", 1);
            route.setIcon("GitBranch");
            PermissionDO btn = perm(21, 2, "ADMIN", "ACTION", "新增", "system:user:add", null, "ROLE", "1", 1);
            PermissionDO frontPublic = perm(50, 0, "FRONT", "MENU", "首页", null, "/", "PUBLIC", "1", 1);
            PermissionDO frontRoleDir = perm(51, 0, "FRONT", "DIR", "工具", null, null, "ROLE", "1", 2);
            PermissionDO frontPubInRoleDir = perm(52, 51, "FRONT", "MENU", "公开工具", null, "/tool", "PUBLIC", "1", 1);

            when(cacheService.getListOrLoad(eq(PermissionConstants.ALL_PERMISSIONS), eq(PermissionDO.class), any()))
                    .thenReturn(List.of(dir1, emptyDir, menu, route, btn, frontPublic, frontRoleDir, frontPubInRoleDir));

            // 1. 匿名访问 ADMIN -> 空快照
            UserAccessVO anonAdmin = permissionService.myAccess("ADMIN");
            assertThat(anonAdmin.getScope()).isEqualTo("ADMIN");
            assertThat(anonAdmin.getMenus()).isEmpty();
            assertThat(anonAdmin.getRoutes()).isEmpty();
            assertThat(anonAdmin.getActionCodes()).isEmpty();

            // 2. 纯前台登录用户访问 ADMIN -> 空快照
            TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());
            assertThat(permissionService.myAccess("ADMIN").getRoutes()).isEmpty();

            // 3. 匿名访问 FRONT -> 仅 PUBLIC，且混合 accessMode 保留 ROLE DIR 祖先防断链
            TestSecuritySupport.clear();
            UserAccessVO anonFront = permissionService.myAccess("FRONT");
            assertThat(anonFront.getMenus()).extracting(PermissionNavTreeVO::getId).containsExactly(50, 51);
            assertThat(anonFront.getMenus().get(1).getChildren()).extracting(PermissionNavTreeVO::getId).containsExactly(52);
            assertThat(anonFront.getRoutes()).extracting(PermissionRouteVO::getPath).containsExactly("/", "/tool");

            // 4. 内部超管（userId=1，即使无任何 roleIds）访问 ADMIN -> 全量已配置启用节点，空目录被裁剪，ROUTE activeMenu 自动回溯
            TestSecuritySupport.setCurrentUser(TestSecuritySupport.user(1, "admin", "超管", List.of(), List.of(), true));
            UserAccessVO superAdmin = permissionService.myAccess("ADMIN");
            assertThat(superAdmin.getMenus()).extracting(PermissionNavTreeVO::getId).containsExactly(1);
            assertThat(superAdmin.getMenus().get(0).getChildren().get(0).getDescription()).isEqualTo("管理用户");
            assertThat(superAdmin.getRoutes()).hasSize(2);
            assertThat(superAdmin.getRoutes().get(1).getActiveMenu()).isEqualTo("/console/user");
            assertThat(superAdmin.getRoutes().get(1).getIcon()).isEqualTo("GitBranch");
            assertThat(superAdmin.getActionCodes()).containsExactly("system:user:add");
        }

        @Test
        @DisplayName("普通后台子管理员（admin=true 非超管）应严格受 ROLE_PERMISSIONS 缓存约束")
        void myAccessAndHasCodeShouldRestrictSubAdmin() {
            PermissionDO menu = perm(2, 0, "ADMIN", "MENU", "网址收藏", null, "/console/website", "ROLE", "1", 1);
            PermissionDO btnView = perm(21, 2, "ADMIN", "ACTION", "导出", "website:item:export", null, "ROLE", "1", 1);
            PermissionDO btnDel = perm(22, 2, "ADMIN", "ACTION", "删除", "website:item:delete", null, "ROLE", "1", 2);
            when(cacheService.getListOrLoad(eq(PermissionConstants.ALL_PERMISSIONS), eq(PermissionDO.class), any()))
                    .thenReturn(List.of(menu, btnView, btnDel));

            // 普通子管理员 roleId=3，admin=true
            TestSecuritySupport.setCurrentUser(TestSecuritySupport.user(10, "ops", "运营", List.of(3), List.of(), true));
            String hashKey = PermissionConstants.ROLE_PERMISSIONS.prefix();
            when(cacheService.hGet(hashKey, "3", PermissionServiceImpl.PermissionIdListCache.class)).thenReturn(null);
            when(permissionMapper.selectPermissionIdsByRoleId(3)).thenReturn(List.of(2, 21));
            when(cacheService.getExpire(hashKey)).thenReturn(-1L);

            UserAccessVO access = permissionService.myAccess("ADMIN");
            assertThat(access.getActionCodes()).containsExactly("website:item:export");
            verify(cacheService).expire(hashKey, PermissionConstants.ROLE_PERMISSIONS.ttl());

            when(cacheService.hGet(hashKey, "3", PermissionServiceImpl.PermissionIdListCache.class))
                    .thenReturn(new PermissionServiceImpl.PermissionIdListCache(List.of(2, 21)));
            assertThat(permissionService.hasCode("website:item:export")).isTrue();
            assertThat(permissionService.hasCode("website:item:delete")).isFalse();

            // 内部超管 hasCode 直接返回 true
            TestSecuritySupport.setCurrentUser(TestSecuritySupport.adminUser());
            assertThat(permissionService.hasCode("any:unregistered:code")).isTrue();
        }
    }

    private static PermissionDO perm(Integer id,
                                     Integer parentId,
                                     String scope,
                                     String type,
                                     String name,
                                     String code,
                                     String path,
                                     String accessMode,
                                     String status,
                                     Integer sort) {
        PermissionDO p = new PermissionDO();
        p.setId(id);
        p.setParentId(parentId);
        p.setScope(scope);
        p.setType(type);
        p.setName(name);
        p.setCode(code);
        p.setPath(path);
        p.setAccessMode(accessMode);
        p.setStatus(status);
        p.setSort(sort);
        return p;
    }

    private static PermissionUpdateDTO updateDto(Integer id,
                                                 Integer parentId,
                                                 String scope,
                                                 String type,
                                                 String name,
                                                 String path) {
        PermissionUpdateDTO dto = new PermissionUpdateDTO();
        dto.setId(id);
        dto.setParentId(parentId);
        dto.setScope(scope);
        dto.setType(type);
        dto.setName(name);
        dto.setPath(path);
        return dto;
    }

    private static PermissionBatchSortDTO.PermissionSortItemDTO sortItem(Integer id, Integer parentId, Integer sort) {
        PermissionBatchSortDTO.PermissionSortItemDTO item = new PermissionBatchSortDTO.PermissionSortItemDTO();
        item.setId(id);
        item.setParentId(parentId);
        item.setSort(sort);
        return item;
    }

}
