package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.constant.UserConstants;
import com.cat.simple.system.mapper.OrgMapper;
import com.cat.simple.system.mapper.RoleMapper;
import com.cat.simple.system.mapper.UserExtendMapper;
import com.cat.simple.system.mapper.UserMapper;
import com.cat.simple.system.model.dto.UserQueryDTO;
import com.cat.simple.system.model.entity.OrgDO;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.model.entity.UserOrgPair;
import com.cat.simple.system.model.entity.UserRolePair;
import com.cat.simple.system.model.entity.UserExtendDO;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.model.vo.UserVO;
import com.cat.simple.system.service.OrgService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 用户模块 Service 层完整单元测试样板（L1 纯单测，按能力域使用 {@link Nested} 分组）。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserServiceImpl 用户服务单元测试")
class UserServiceImplTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private UserExtendMapper userExtendMapper;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private OrgMapper orgMapper;
    @Mock
    private OrgService orgService;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private CacheService cacheService;

    @InjectMocks
    private UserServiceImpl userService;

    @BeforeAll
    static void initMybatisLambdaCache() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserDO.class);
    }

    /* ========== 1. 查询、分页与数据组装 ========== */

    @Nested
    @DisplayName("查询与数据组装")
    class QueryAndAssembleTests {

        @Test
        @DisplayName("分页查询在入参为 null 时应安全兜底，并批量回填用户扩展信息")
        void queryPageShouldDefaultQueryAndBatchFillUserExtends() {
            // given
            UserVO u1 = new UserVO();
            u1.setId(10);
            u1.setUsername("alice");

            UserVO u2 = new UserVO();
            u2.setId(11);
            u2.setUsername("bob");

            Page<UserVO> mpPage = new Page<>(1, 10, 2);
            mpPage.setRecords(List.of(u1, u2));

            UserExtendDO extend10 = new UserExtendDO();
            extend10.setUserId(10);
            extend10.setSex("女");
            extend10.setMail("alice@example.com");
            extend10.setPhone(13800138000L);

            when(userMapper.selectUserPage(any(IPage.class), any(UserQueryDTO.class))).thenReturn(mpPage);
            when(userExtendMapper.selectByIds(List.of(10, 11))).thenReturn(List.of(extend10));

            // when
            PageResult<UserVO> result = userService.queryPage(null);

            // then
            assertThat(result.getTotal()).isEqualTo(2L);
            assertThat(result.getRecords()).hasSize(2);
            assertThat(result.getRecords().get(0).getUserExtend()).isNotNull();
            assertThat(result.getRecords().get(0).getUserExtend().getMail()).isEqualTo("alice@example.com");
            assertThat(result.getRecords().get(1).getUserExtend()).isNull();
        }

        @Test
        @DisplayName("getDisplayNamesByIds：仅查主表返回昵称/账号映射，不查机构表也不碰 OrgService")
        void getDisplayNamesByIdsSkipsOrgLookup() {
            when(userMapper.selectList(any())).thenReturn(List.of(
                    buildUser(10, "alice", "爱丽丝"),
                    buildUser(11, "bob", "")));

            Map<Integer, String> names = userService.getDisplayNamesByIds(List.of(10, 11, 10));
            assertThat(names).containsEntry(10, "爱丽丝").containsEntry(11, "bob").hasSize(2);
            verify(userMapper, never()).selectUserOrgPairs(any());
            verifyNoInteractions(orgService);
        }

        @Test
        @DisplayName("用户详情在缺少扩展记录时应返回空 UserExtendVO 而不是 null")
        void getUserInfoShouldReturnEmptyExtendWhenExtendMissing() {
            // given
            UserDO user = buildUser(10, "alice", "爱丽丝");
            when(userMapper.selectById(10)).thenReturn(user);
            when(userExtendMapper.selectById(10)).thenReturn(null);

            // when
            UserVO vo = userService.getUserInfo(10);

            // then
            assertThat(vo.getId()).isEqualTo(10);
            assertThat(vo.getUsername()).isEqualTo("alice");
            assertThat(vo.getUserExtend()).isNotNull();
            assertThat(vo.getUserExtend().getMail()).isNull();
        }

        @Test
        @DisplayName("查询不存在的用户详情应抛出业务异常")
        void getUserInfoShouldThrowWhenUserNotFound() {
            when(userMapper.selectById(999)).thenReturn(null);

            assertThatThrownBy(() -> userService.getUserInfo(999))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("用户不存在");
        }

        @Test
        @DisplayName("查询用户已绑定角色应正确转换为 RoleVO 列表")
        void getRolesByUserIdShouldConvertToVoList() {
            RoleDO role = buildRole(2, "普通角色", "0");
            when(roleMapper.getRolesByUserId(10)).thenReturn(List.of(role));

            List<RoleVO> roles = userService.getRolesByUserId(10);

            assertThat(roles).hasSize(1);
            assertThat(roles.get(0).getId()).isEqualTo(2);
            assertThat(roles.get(0).getName()).isEqualTo("普通角色");
        }

        @Test
        @DisplayName("根据机构 ID 列表组装机构路径时，应兼容虚拟根节点、多级拼接并忽略失效 ID")
        void buildOrgsByIdsShouldResolveRootAndNestedFullPaths() {
            // given: 全部(-1) -> 总公司(10) -> 研发部(20) -> 后端组(30)
            OrgTreeVO backend = new OrgTreeVO().setId(30).setName("后端组");
            OrgTreeVO rd = new OrgTreeVO().setId(20).setName("研发部").setChildren(List.of(backend));
            OrgTreeVO company = new OrgTreeVO().setId(10).setName("总公司").setChildren(List.of(rd));
            OrgTreeVO root = new OrgTreeVO()
                    .setId(OrgConstants.ROOT_PARENT_ID)
                    .setName(OrgConstants.ROOT_ORG_NAME)
                    .setChildren(List.of(company));

            when(orgService.getOrgTree()).thenReturn(root);

            // when
            List<OrgVO> orgs = userService.buildOrgsByIds(List.of(OrgConstants.ROOT_PARENT_ID, 30, 9999));

            // then
            assertThat(orgs).hasSize(2);
            assertThat(orgs.get(0).getId()).isEqualTo(OrgConstants.ROOT_PARENT_ID);
            assertThat(orgs.get(0).getName()).isEqualTo(OrgConstants.ROOT_ORG_NAME);
            assertThat(orgs.get(1).getId()).isEqualTo(30);
            assertThat(orgs.get(1).getName()).isEqualTo("总公司/研发部/后端组");
        }

        @Test
        @DisplayName("机构 ID 列表为空时应直接返回空列表，不触发机构树查询")
        void buildOrgsByIdsShouldShortCircuitWhenEmpty() {
            assertThat(userService.buildOrgsByIds(Collections.emptyList())).isEmpty();
            assertThat(userService.buildOrgsByIds(null)).isEmpty();
            verifyNoInteractions(orgService);
        }

        @Test
        @DisplayName("构建 LoginUser 时，角色 ID=1 或 admin='1' 任一满足即应判定为管理员")
        void buildLoginUserShouldDetectAdminByRoleIdOrAdminFlag() {
            // given
            UserDO user = buildUser(20, "ops", "运维");
            RoleDO customAdminRole = buildRole(5, "业务管理员", "1");
            when(roleMapper.getRolesByUserId(20)).thenReturn(List.of(buildRole(2, "普通用户", "0"), customAdminRole));
            when(orgMapper.getOrgIdsByUserId(20)).thenReturn(List.of(10, 20));

            // when
            LoginUser loginUser = userService.buildLoginUser(user);

            // then
            assertThat(loginUser).isNotNull();
            assertThat(loginUser.getUserId()).isEqualTo(20);
            assertThat(loginUser.getUsername()).isEqualTo("ops");
            assertThat(loginUser.getRoleIds()).containsExactly(2, 5);
            assertThat(loginUser.getOrgIds()).containsExactly(10, 20);
            assertThat(loginUser.isAdmin()).isTrue();
        }

        @Test
        @DisplayName("空参数边界：getByUsername / selectorInitByIds / getUserExtendCached / buildLoginUser 应安全短路")
        void emptyInputsShouldShortCircuitWithoutExternalCalls() {
            assertThat(userService.getByUsername("   ")).isNull();
            assertThat(userService.selectorInitByIds(Collections.emptyList())).isEmpty();
            assertThat(userService.getUserExtendCached(null)).isNull();
            assertThat(userService.buildLoginUser(null)).isNull();

            verifyNoInteractions(userMapper, userExtendMapper, roleMapper, orgMapper, cacheService);
        }
    }

    /* ========== 2. 删除用户与重置密码 ========== */

    @Nested
    @DisplayName("删除用户与重置密码")
    class DeleteAndResetPasswordTests {

        @Test
        @DisplayName("删除超级管理员账号（ID=1）应被拒绝，且不执行任何删除或缓存操作")
        void deleteShouldRejectSuperAdminUser() {
            when(userMapper.selectById(UserConstants.SUPER_ADMIN_USER_ID))
                    .thenReturn(buildUser(UserConstants.SUPER_ADMIN_USER_ID, "admin", "超管"));

            assertThatThrownBy(() -> userService.delete(UserConstants.SUPER_ADMIN_USER_ID))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("超级管理员账号不允许删除");

            verify(userMapper, never()).deleteById(any(Integer.class));
            verifyNoInteractions(cacheService);
        }

        @Test
        @DisplayName("删除持有管理员角色（roleId=1）的用户应被拒绝")
        void deleteShouldRejectUserHoldingAdminRole() {
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "subadmin", "子管理员"));
            when(roleMapper.getRolesByUserId(10)).thenReturn(List.of(buildRole(RoleConstants.ROLE_ADMIN_ID, "管理员", "1")));

            assertThatThrownBy(() -> userService.delete(10))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("该用户拥有管理员角色，不允许删除");

            verify(userMapper, never()).deleteById(any(Integer.class));
            verifyNoInteractions(cacheService);
        }

        @Test
        @DisplayName("删除普通用户应级联解除角色与机构关系，并清理三项用户缓存")
        void deleteShouldRemoveRelationsAndEvictAllThreeCaches() {
            // given
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "alice", "爱丽丝"));
            when(roleMapper.getRolesByUserId(10)).thenReturn(List.of(buildRole(RoleConstants.ROLE_DEFAULT_ID, "默认", "0")));

            // when
            userService.delete(10);

            // then
            verify(userMapper).deleteRolesByUserId(10);
            verify(userMapper).deleteOrgsByUserId(10);
            verify(userMapper).deleteById(10);
            verify(cacheService).delete(UserConstants.LOGIN_USER, 10);
            verify(cacheService).delete(UserConstants.USER_TOKENS, 10);
            verify(cacheService).delete(UserConstants.USER_EXTEND, 10);
        }

        @Test
        @DisplayName("重置用户密码应写入默认密码密文，并同时清理登录信息与在线 Token 缓存")
        void resetPasswordShouldEncodeDefaultPasswordAndKickOnlineTokens() {
            // given
            UserDO user = buildUser(10, "alice", "爱丽丝");
            when(userMapper.selectById(10)).thenReturn(user);
            when(passwordEncoder.encode(UserConstants.DEFAULT_PASSWORD)).thenReturn("encoded-default");

            // when
            userService.resetPassword(10);

            // then
            ArgumentCaptor<UserDO> captor = ArgumentCaptor.forClass(UserDO.class);
            verify(userMapper).updateById(captor.capture());
            assertThat(captor.getValue().getPassword()).isEqualTo("encoded-default");
            verify(cacheService).delete(UserConstants.LOGIN_USER, 10);
            verify(cacheService).delete(UserConstants.USER_TOKENS, 10);
        }
    }

    /* ========== 3. 角色与机构绑定 / 解绑 ========== */

    @Nested
    @DisplayName("角色与机构绑定解绑")
    class RoleAndOrgBindingTests {

        @Test
        @DisplayName("绑定不存在的角色应抛出业务异常")
        void addRoleShouldRejectWhenRoleNotFound() {
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "alice", "爱丽丝"));
            when(roleMapper.selectById(88)).thenReturn(null);

            assertThatThrownBy(() -> userService.addRole(10, 88))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("角色不存在");

            verify(userMapper, never()).insertUserAndRole(any(), any(), any());
        }

        @Test
        @DisplayName("重复绑定同一角色应抛出业务异常")
        void addRoleShouldRejectDuplicateBinding() {
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "alice", "爱丽丝"));
            when(roleMapper.selectById(3)).thenReturn(buildRole(3, "运营", "0"));
            when(roleMapper.getRolesByUserId(10)).thenReturn(List.of(buildRole(3, "运营", "0")));

            assertThatThrownBy(() -> userService.addRole(10, 3))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("角色已绑定，无需重复绑定");

            verify(userMapper, never()).insertUserAndRole(any(), any(), any());
        }

        @Test
        @DisplayName("绑定角色成功应写入关联，仅清理 LoginUser 缓存（不踢下线 Token）")
        void addRoleShouldInsertAndEvictLoginUserOnly() {
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "alice", "爱丽丝"));
            when(roleMapper.selectById(3)).thenReturn(buildRole(3, "运营", "0"));
            when(roleMapper.getRolesByUserId(10)).thenReturn(List.of(buildRole(2, "默认", "0")));

            userService.addRole(10, 3);

            verify(userMapper).insertUserAndRole(eq(10), eq(3), any(LocalDateTime.class));
            verify(cacheService).delete(UserConstants.LOGIN_USER, 10);
            verify(cacheService, never()).delete(UserConstants.USER_TOKENS, 10);
        }

        @Test
        @DisplayName("解绑超级管理员角色或默认角色应被拒绝")
        void deleteRoleShouldProtectSuperAdminAndDefaultRole() {
            when(userMapper.selectById(UserConstants.SUPER_ADMIN_USER_ID))
                    .thenReturn(buildUser(UserConstants.SUPER_ADMIN_USER_ID, "admin", "超管"));
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "alice", "爱丽丝"));

            assertThatThrownBy(() -> userService.deleteRole(UserConstants.SUPER_ADMIN_USER_ID, RoleConstants.ROLE_ADMIN_ID))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("超级管理员角色不允许撤销");

            assertThatThrownBy(() -> userService.deleteRole(10, RoleConstants.ROLE_DEFAULT_ID))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("默认角色不允许解绑");

            verify(userMapper, never()).removeUserAndRole(any(), any());
            verifyNoInteractions(cacheService);
        }

        @Test
        @DisplayName("解绑普通角色成功应移除关联并仅清理 LoginUser 缓存")
        void deleteRoleShouldRemoveAndEvictLoginUserOnly() {
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "alice", "爱丽丝"));

            userService.deleteRole(10, 3);

            verify(userMapper).removeUserAndRole(10, 3);
            verify(cacheService).delete(UserConstants.LOGIN_USER, 10);
            verify(cacheService, never()).delete(UserConstants.USER_TOKENS, 10);
        }

        @Test
        @DisplayName("绑定虚拟根机构（-1）不应查库校验机构存在性，绑定后仅清理 LoginUser 缓存")
        void addOrgShouldAllowRootOrgWithoutOrgLookup() {
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "alice", "爱丽丝"));
            when(orgMapper.getOrgIdsByUserId(10)).thenReturn(Collections.emptyList());

            userService.addOrg(10, OrgConstants.ROOT_PARENT_ID);

            verify(orgMapper, never()).selectById(any());
            verify(userMapper).insertUserAndOrg(eq(10), eq(OrgConstants.ROOT_PARENT_ID), any(LocalDateTime.class));
            verify(cacheService).delete(UserConstants.LOGIN_USER, 10);
            verify(cacheService, never()).delete(UserConstants.USER_TOKENS, 10);
        }

        @Test
        @DisplayName("绑定不存在的机构或重复绑定机构应抛出业务异常")
        void addOrgShouldRejectMissingOrDuplicateOrg() {
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "alice", "爱丽丝"));
            when(orgMapper.selectById(88)).thenReturn(null);

            OrgDO existingOrg = new OrgDO();
            existingOrg.setId(20);
            when(orgMapper.selectById(20)).thenReturn(existingOrg);
            when(orgMapper.getOrgIdsByUserId(10)).thenReturn(List.of(20));

            assertThatThrownBy(() -> userService.addOrg(10, 88))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("机构不存在");

            assertThatThrownBy(() -> userService.addOrg(10, 20))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("机构已绑定，无需重复绑定");

            verify(userMapper, never()).insertUserAndOrg(any(), any(), any());
        }

        @Test
        @DisplayName("解绑机构成功应移除关联并仅清理 LoginUser 缓存")
        void deleteOrgShouldRemoveAndEvictLoginUserOnly() {
            when(userMapper.selectById(10)).thenReturn(buildUser(10, "alice", "爱丽丝"));

            userService.deleteOrg(10, 20);

            verify(userMapper).removeUserAndOrg(10, 20);
            verify(cacheService).delete(UserConstants.LOGIN_USER, 10);
            verify(cacheService, never()).delete(UserConstants.USER_TOKENS, 10);
        }

        @Test
        @DisplayName("buildLoginUser 对 SUPER_ADMIN_USER_ID 即使未绑定角色也应置 admin=true")
        void buildLoginUserShouldMarkSuperAdminUserIdAsAdminWithoutRoles() {
            when(roleMapper.getRolesByUserId(UserConstants.SUPER_ADMIN_USER_ID)).thenReturn(Collections.emptyList());
            when(orgMapper.getOrgIdsByUserId(UserConstants.SUPER_ADMIN_USER_ID)).thenReturn(Collections.emptyList());

            LoginUser loginUser = userService.buildLoginUser(buildUser(UserConstants.SUPER_ADMIN_USER_ID, "admin", "超管"));

            assertThat(loginUser).isNotNull();
            assertThat(loginUser.isAdmin()).isTrue();
            assertThat(loginUser.getRoleIds()).isEmpty();
        }

        @Test
        @DisplayName("mapActiveUserIdsByRoleIds 与 mapActiveUserIdsByOrgIds 批量分组去重且空集合短路")
        void mapActiveUserIdsByRoleAndOrgIdsGroupsAndDeduplicates() {
            assertThat(userService.mapActiveUserIdsByRoleIds(List.of())).isEmpty();
            assertThat(userService.mapActiveUserIdsByOrgIds(null)).isEmpty();
            verifyNoInteractions(userMapper);

            UserRolePair r1 = new UserRolePair();
            r1.setRoleId(2);
            r1.setUserId(10);
            UserRolePair r2 = new UserRolePair();
            r2.setRoleId(2);
            r2.setUserId(20);
            UserRolePair rDup = new UserRolePair();
            rDup.setRoleId(2);
            rDup.setUserId(10);
            when(userMapper.selectActiveRoleUserPairs(List.of(2, 3))).thenReturn(List.of(r1, r2, rDup));

            UserOrgPair o1 = new UserOrgPair();
            o1.setOrgId(100);
            o1.setUserId(10);
            UserOrgPair o2 = new UserOrgPair();
            o2.setOrgId(101);
            o2.setUserId(30);
            when(userMapper.selectActiveOrgUserPairs(List.of(100, 101))).thenReturn(List.of(o1, o2));

            assertThat(userService.mapActiveUserIdsByRoleIds(List.of(2, 3, 2)))
                    .containsEntry(2, List.of(10, 20))
                    .doesNotContainKey(3);
            assertThat(userService.mapActiveUserIdsByOrgIds(List.of(100, 101)))
                    .containsEntry(100, List.of(10))
                    .containsEntry(101, List.of(30));
        }
    }

    private static UserDO buildUser(Integer id, String username, String nickname) {
        UserDO user = new UserDO();
        user.setId(id);
        user.setUsername(username);
        user.setNickname(nickname);
        user.setPassword("hashed-pass");
        return user;
    }

    private static RoleDO buildRole(Integer id, String name, String admin) {
        RoleDO role = new RoleDO();
        role.setId(id);
        role.setName(name);
        role.setAdmin(admin);
        return role;
    }

}
