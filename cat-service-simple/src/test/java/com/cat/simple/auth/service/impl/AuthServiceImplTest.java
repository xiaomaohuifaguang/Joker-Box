package com.cat.simple.auth.service.impl;

import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.auth.config.AuthProperties;
import com.cat.simple.auth.model.dto.ChangePasswordDTO;
import com.cat.simple.auth.model.dto.LoginDTO;
import com.cat.simple.auth.model.vo.CurrentUserVO;
import com.cat.simple.auth.util.JwtTokenProvider;
import com.cat.simple.file.service.FileService;
import com.cat.simple.mail.service.MailService;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.constant.UserConstants;
import com.cat.simple.system.mapper.UserExtendMapper;
import com.cat.simple.system.mapper.UserMapper;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.model.vo.UserExtendVO;
import com.cat.simple.system.service.MenuService;
import com.cat.simple.system.service.RoleService;
import com.cat.simple.system.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 样板 ②（Service 层纯单元测试）：使用 Mockito 隔离外部依赖，专注验证核心业务分支、缓存一致性与安全边界。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AuthServiceImpl 认证服务单元测试")
class AuthServiceImplTest {

    @Mock
    private UserService userService;
    @Mock
    private RoleService roleService;
    @Mock
    private MenuService menuService;
    @Mock
    private MailService mailService;
    @Mock
    private FileService fileService;
    @Mock
    private UserMapper userMapper;
    @Mock
    private UserExtendMapper userExtendMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private CacheService cacheService;
    @Mock
    private JwtTokenProvider jwtTokenProvider;
    @Spy
    private AuthProperties authProperties = new AuthProperties();

    @InjectMocks
    private AuthServiceImpl authService;

    @AfterEach
    void tearDown() {
        TestSecuritySupport.clear();
    }

    @Test
    @DisplayName("登录密码不匹配时应抛出 401 业务异常，且不签发令牌或写缓存")
    void loginShouldThrowUnauthorizedWhenPasswordDoesNotMatch() {
        // given
        LoginDTO dto = new LoginDTO();
        dto.setUsername("alice");
        dto.setPassword("wrong-pass");

        UserDO user = new UserDO();
        user.setId(1001);
        user.setUsername("alice");
        user.setPassword("hashed-secret");

        when(userService.getByUsername("alice")).thenReturn(user);
        when(passwordEncoder.matches("wrong-pass", "hashed-secret")).thenReturn(false);

        // when & then
        assertThatThrownBy(() -> authService.login(dto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("用户名或密码错误")
                .extracting(ex -> ((BaseBusinessException) ex).getCode())
                .isEqualTo(HttpResultStatus.UNAUTHORIZED.code());

        verifyNoInteractions(jwtTokenProvider, cacheService);
    }

    @Test
    @DisplayName("登录成功且已达最大设备上限时，应按 FIFO 淘汰最早令牌并刷新 LoginUser 缓存")
    void loginShouldEvictOldestTokenWhenDeviceLimitReached() {
        // given
        authProperties.setTokenExpireSeconds(3600L);
        authProperties.setMaxLoginDevices(3);

        LoginDTO dto = new LoginDTO();
        dto.setUsername("alice");
        dto.setPassword("Secret123!");

        UserDO user = new UserDO();
        user.setId(1001);
        user.setUsername("alice");
        user.setPassword("hashed-secret");

        LoginUser loginUser = TestSecuritySupport.defaultUser();
        long expireAt = System.currentTimeMillis() + 3_600_000L;
        JwtTokenProvider.IssuedToken issued = new JwtTokenProvider.IssuedToken("jwt-token-xyz", "jti-new", expireAt);
        String tokenKey = UserConstants.USER_TOKENS.key(1001);

        when(userService.getByUsername("alice")).thenReturn(user);
        when(passwordEncoder.matches("Secret123!", "hashed-secret")).thenReturn(true);
        when(jwtTokenProvider.createToken(1001, "alice", 3600L)).thenReturn(issued);
        when(cacheService.zCard(tokenKey)).thenReturn(3L);
        when(userService.buildLoginUser(user)).thenReturn(loginUser);

        // when
        String token = authService.login(dto);

        // then
        assertThat(token).isEqualTo("jwt-token-xyz");
        verify(cacheService).zRemoveRangeByScore(eq(tokenKey), eq(Double.NEGATIVE_INFINITY), anyDouble());
        verify(cacheService).zRemoveRange(tokenKey, 0L, 0L);
        verify(cacheService).zAdd(tokenKey, "jti-new", expireAt);
        verify(cacheService).expire(tokenKey, Duration.ofSeconds(3600L));
        verify(cacheService).set(UserConstants.LOGIN_USER.key(1001), loginUser, Duration.ofSeconds(3600L));
    }

    @Test
    @DisplayName("获取当前用户信息应完全基于 LoginUser 与组件缓存组装，不触发任何 Mapper SQL")
    void currentUserInfoShouldAssembleFromCachesWithoutDirectMapperQueries() {
        // given
        LoginUser loginUser = TestSecuritySupport.defaultUser();
        TestSecuritySupport.setCurrentUser(loginUser);

        RoleVO role = new RoleVO();
        role.setId(2);
        role.setName("普通角色");

        OrgVO org = new OrgVO();
        org.setId(10);
        org.setName("研发部");

        UserExtendVO extend = new UserExtendVO();
        extend.setUserId(1001);
        extend.setSex("女");
        extend.setMail("alice@example.com");
        extend.setPhone(13800138000L);

        when(roleService.listByIds(List.of(2))).thenReturn(List.of(role));
        when(userService.buildOrgsByIds(List.of(10))).thenReturn(List.of(org));
        when(userService.getUserExtendCached(1001)).thenReturn(extend);
        when(menuService.queryAllPathByAuth()).thenReturn(List.of("/dashboard", "/system/user"));

        // when
        CurrentUserVO vo = authService.currentUserInfo();

        // then
        assertThat(vo.getUserId()).isEqualTo(1001);
        assertThat(vo.getUsername()).isEqualTo("alice");
        assertThat(vo.getNickname()).isEqualTo("爱丽丝");
        assertThat(vo.isAdmin()).isFalse();
        assertThat(vo.getRoles()).containsExactly(role);
        assertThat(vo.getOrgs()).containsExactly(org);
        assertThat(vo.getMail()).isEqualTo("alice@example.com");
        assertThat(vo.getPhone()).isEqualTo(13800138000L);
        assertThat(vo.getAuthPaths()).containsExactly("/dashboard", "/system/user");
        verifyNoInteractions(userMapper, userExtendMapper);
    }

    @Test
    @DisplayName("修改密码成功后应更新密文，并清理 LoginUser 与全部在线 Token 缓存")
    void changePasswordShouldUpdatePasswordAndEvictAuthCaches() {
        // given
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());

        UserDO existing = new UserDO();
        existing.setId(1001);
        existing.setUsername("alice");
        existing.setPassword("old-hash");

        ChangePasswordDTO dto = new ChangePasswordDTO();
        dto.setOldPassword("OldPass123");
        dto.setNewPassword("NewPass456");

        when(userMapper.selectById(1001)).thenReturn(existing);
        when(passwordEncoder.matches("OldPass123", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("NewPass456")).thenReturn("new-hash");

        // when
        authService.changePassword(dto);

        // then
        ArgumentCaptor<UserDO> userCaptor = ArgumentCaptor.forClass(UserDO.class);
        verify(userMapper).updateById(userCaptor.capture());
        assertThat(userCaptor.getValue().getPassword()).isEqualTo("new-hash");
        verify(cacheService).delete(UserConstants.LOGIN_USER, 1001);
        verify(cacheService).delete(UserConstants.USER_TOKENS, 1001);
    }

    @Test
    @DisplayName("修改密码原密码错误时应拒绝修改且不触发缓存清理")
    void changePasswordShouldRejectWrongOldPassword() {
        // given
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());

        UserDO existing = new UserDO();
        existing.setId(1001);
        existing.setPassword("old-hash");

        ChangePasswordDTO dto = new ChangePasswordDTO();
        dto.setOldPassword("WrongOldPass");
        dto.setNewPassword("NewPass456");

        when(userMapper.selectById(1001)).thenReturn(existing);
        when(passwordEncoder.matches("WrongOldPass", "old-hash")).thenReturn(false);

        // when & then
        assertThatThrownBy(() -> authService.changePassword(dto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("原密码错误");

        verify(userMapper, never()).updateById(any(UserDO.class));
        verifyNoInteractions(cacheService);
    }

}
