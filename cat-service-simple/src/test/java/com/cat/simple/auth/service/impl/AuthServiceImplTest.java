package com.cat.simple.auth.service.impl;

import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.auth.config.AuthProperties;
import com.cat.simple.auth.model.dto.ChangePasswordDTO;
import com.cat.simple.auth.model.dto.LoginDTO;
import com.cat.simple.auth.model.dto.ProfileUpdateDTO;
import com.cat.simple.auth.model.dto.RegisterDTO;
import com.cat.simple.auth.model.vo.CurrentUserVO;
import com.cat.simple.auth.util.JwtTokenProvider;
import com.cat.simple.file.service.FileService;
import com.cat.simple.mail.service.MailService;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.constant.UserConstants;
import com.cat.simple.system.mapper.UserExtendMapper;
import com.cat.simple.system.mapper.UserMapper;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.model.entity.UserExtendDO;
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
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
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

    @Test
    @DisplayName("注册应校验账号/密码/邮箱/重名/验证码，成功后写库、绑默认角色、消费验证码并清缓存")
    void registerShouldValidateAndPersistUserExtendAndRole() {
        // 账号不合法
        RegisterDTO badAccount = buildRegisterDto("123", "Password123", "alice@example.com", "123456");
        assertThatThrownBy(() -> authService.register(badAccount))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("账号不符合规范");

        // 密码不合法
        RegisterDTO badPass = buildRegisterDto("alice", "123", "alice@example.com", "123456");
        assertThatThrownBy(() -> authService.register(badPass))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("密码格式错误");

        // 邮箱不合法
        RegisterDTO badMail = buildRegisterDto("alice", "Password123", "invalid-mail", "123456");
        assertThatThrownBy(() -> authService.register(badMail))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("邮箱格式不正确");

        // 验证码错误
        RegisterDTO dto = buildRegisterDto("alice", "Password123", "Alice@Example.com", "123456");
        dto.setSex("其他");
        when(userService.getByUsername("alice")).thenReturn(null);
        when(mailService.verifyCode("alice@example.com", "123456")).thenReturn(false);
        assertThatThrownBy(() -> authService.register(dto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("验证码不正确或已过期");

        // 正常注册
        when(mailService.verifyCode("alice@example.com", "123456")).thenReturn(true);
        when(passwordEncoder.encode("Password123")).thenReturn("encoded-pass");
        doAnswer(inv -> {
            UserDO u = inv.getArgument(0);
            u.setId(2001);
            return 1;
        }).when(userMapper).insert(any(UserDO.class));

        authService.register(dto);

        verify(userExtendMapper).insert(any(UserExtendDO.class));
        verify(userMapper).insertUserAndRole(eq(2001), eq(RoleConstants.ROLE_DEFAULT_ID), any(LocalDateTime.class));
        verify(mailService).consumeCode("alice@example.com");
        verify(cacheService).delete(UserConstants.LOGIN_USER, 2001);
        verify(cacheService).delete(UserConstants.USER_EXTEND, 2001);
    }

    @Test
    @DisplayName("退出登录移除当前 jti；若为最后一台在线设备应一并清理 token 集合与 LoginUser 缓存")
    void logoutShouldRemoveJtiAndCleanLoginUserWhenLastDevice() {
        JwtTokenProvider.JwtPayload payload = new JwtTokenProvider.JwtPayload(1001, "alice", "jti-1", new Date());
        String tokenKey = UserConstants.USER_TOKENS.key(1001);
        when(jwtTokenProvider.parseToken("Bearer t1")).thenReturn(payload);
        when(cacheService.zCard(tokenKey)).thenReturn(0L);

        authService.logout("Bearer t1");

        verify(cacheService).zRemove(tokenKey, "jti-1");
        verify(cacheService).delete(tokenKey);
        verify(cacheService).delete(UserConstants.LOGIN_USER, 1001);
    }

    @Test
    @DisplayName("校验令牌应校验 ZSet 有效性与过期时间，并在 LoginUser 缓存未命中时回源数据库")
    void verifyTokenShouldCheckZSetAndFallbackToDbOnCacheMiss() {
        // 无效 JWT
        when(jwtTokenProvider.parseToken("bad")).thenReturn(null);
        assertThat(authService.verifyToken("bad")).isNull();

        // 已过期或已踢出
        JwtTokenProvider.JwtPayload payload = new JwtTokenProvider.JwtPayload(1001, "alice", "jti-1", new Date());
        String tokenKey = UserConstants.USER_TOKENS.key(1001);
        when(jwtTokenProvider.parseToken("valid")).thenReturn(payload);
        when(cacheService.zScore(tokenKey, "jti-1")).thenReturn((double) (System.currentTimeMillis() - 1000L));
        assertThat(authService.verifyToken("valid")).isNull();

        // 有效令牌 + 回源加载 LoginUser
        when(cacheService.zScore(tokenKey, "jti-1")).thenReturn((double) (System.currentTimeMillis() + 60_000L));
        UserDO dbUser = new UserDO();
        dbUser.setId(1001);
        dbUser.setUsername("alice");
        LoginUser expected = TestSecuritySupport.defaultUser();
        when(userMapper.selectById(1001)).thenReturn(dbUser);
        when(userService.buildLoginUser(dbUser)).thenReturn(expected);
        when(cacheService.getOrLoad(eq(UserConstants.LOGIN_USER.key(1001)), eq(LoginUser.class), any(Duration.class), any()))
                .thenAnswer(inv -> {
                    Supplier<LoginUser> loader = inv.getArgument(3);
                    return loader.get();
                });

        assertThat(authService.verifyToken("valid")).isSameAs(expected);
    }

    @Test
    @DisplayName("更新个人资料：修改用户名时应校验唯一性并踢出在线令牌；仅改昵称/扩展不踢令牌")
    void updateProfileShouldEvictTokensOnlyWhenUsernameChanges() {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());

        UserDO existing = new UserDO();
        existing.setId(1001);
        existing.setUsername("alice");
        when(userMapper.selectById(1001)).thenReturn(existing);
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(userExtendMapper.selectById(1001)).thenReturn(null);

        ProfileUpdateDTO dto = new ProfileUpdateDTO();
        dto.setUsername("alice_new");
        dto.setNickname("新昵称");
        dto.setSex("女");
        dto.setPhone(13900139000L);

        authService.updateProfile(dto);

        verify(userMapper).updateById(existing);
        verify(userExtendMapper).insert(any(UserExtendDO.class));
        verify(cacheService).delete(UserConstants.LOGIN_USER, 1001);
        verify(cacheService).delete(UserConstants.USER_EXTEND, 1001);
        verify(cacheService).delete(UserConstants.USER_TOKENS, 1001);
    }

    @Test
    @DisplayName("发验证码与头像上传下载应直接委派 MailService / FileService")
    void mailAndAvatarDelegatesShouldForwardToTargetServices() {
        authService.sendMailCode("alice@example.com");
        authService.uploadAvatar(null);
        authService.downloadAvatar(1001, null);

        verify(mailService).sendCode("alice@example.com");
        verify(fileService).uploadAvatar(null);
        verify(fileService).downloadAvatar(1001, null);
    }

    @Test
    @DisplayName("改密边界：账号不存在、新密码格式非法、新旧密码相同均应拒绝")
    void changePasswordShouldValidateAccountFormatAndSamePassword() {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());

        // 账号不存在
        when(userMapper.selectById(1001)).thenReturn(null);
        ChangePasswordDTO dto = new ChangePasswordDTO();
        dto.setOldPassword("OldPass123");
        dto.setNewPassword("123");
        assertThatThrownBy(() -> authService.changePassword(dto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("账号不存在");

        // 新密码格式非法
        UserDO existing = new UserDO();
        existing.setId(1001);
        existing.setPassword("old-hash");
        when(userMapper.selectById(1001)).thenReturn(existing);
        when(passwordEncoder.matches("OldPass123", "old-hash")).thenReturn(true);
        assertThatThrownBy(() -> authService.changePassword(dto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("新密码格式错误");

        // 新旧密码相同
        dto.setNewPassword("OldPass123");
        assertThatThrownBy(() -> authService.changePassword(dto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("新密码不能与旧密码相同");

        verify(userMapper, never()).updateById(any(UserDO.class));
        verifyNoInteractions(cacheService);
    }

    @Test
    @DisplayName("更新资料边界：用户名格式非法/重名应拒绝；仅更新已有扩展资料时不应踢下线令牌")
    void updateProfileShouldValidateUsernameAndKeepTokensWhenUsernameUnchanged() {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());

        UserDO existing = new UserDO();
        existing.setId(1001);
        existing.setUsername("alice");
        when(userMapper.selectById(1001)).thenReturn(existing);

        // 用户名格式非法
        ProfileUpdateDTO badName = new ProfileUpdateDTO();
        badName.setUsername("123");
        assertThatThrownBy(() -> authService.updateProfile(badName))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("账号不符合规范");

        // 用户名已存在
        ProfileUpdateDTO dupName = new ProfileUpdateDTO();
        dupName.setUsername("bob_dup");
        when(userMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> authService.updateProfile(dupName))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("账号已存在");

        // 同用户名更新已有 UserExtendDO -> 不踢下线 Token
        UserExtendDO extend = new UserExtendDO();
        extend.setUserId(1001);
        when(userExtendMapper.selectById(1001)).thenReturn(extend);

        ProfileUpdateDTO normal = new ProfileUpdateDTO();
        normal.setUsername("alice");
        normal.setNickname("爱丽丝2");
        normal.setSex("女");
        normal.setPhone(13800138001L);

        authService.updateProfile(normal);

        verify(userExtendMapper).updateById(extend);
        verify(cacheService).delete(UserConstants.LOGIN_USER, 1001);
        verify(cacheService).delete(UserConstants.USER_EXTEND, 1001);
        verify(cacheService, never()).delete(UserConstants.USER_TOKENS, 1001);
    }

    @Test
    @DisplayName("多端登录下退出单台设备仅移除当前 jti，无效令牌安全忽略；注册重名应拒绝")
    void logoutMultiDeviceInvalidTokenAndRegisterDuplicateShouldBehaveCorrectly() {
        // 无效令牌安全忽略
        when(jwtTokenProvider.parseToken("invalid")).thenReturn(null);
        authService.logout("invalid");

        // 仍有其他设备在线，不删 LoginUser 缓存
        JwtTokenProvider.JwtPayload payload = new JwtTokenProvider.JwtPayload(1001, "alice", "jti-1", new Date());
        String tokenKey = UserConstants.USER_TOKENS.key(1001);
        when(jwtTokenProvider.parseToken("Bearer t1")).thenReturn(payload);
        when(cacheService.zCard(tokenKey)).thenReturn(2L);

        authService.logout("Bearer t1");

        verify(cacheService).zRemove(tokenKey, "jti-1");
        verify(cacheService, never()).delete(tokenKey);
        verify(cacheService, never()).delete(UserConstants.LOGIN_USER, 1001);

        // 注册重名拒绝
        RegisterDTO dupDto = buildRegisterDto("alice", "Password123", "alice@example.com", "123456");
        when(userService.getByUsername("alice")).thenReturn(new UserDO());
        assertThatThrownBy(() -> authService.register(dupDto))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("用户名已存在");
    }

    private static RegisterDTO buildRegisterDto(String username, String password, String mail, String code) {
        RegisterDTO dto = new RegisterDTO();
        dto.setUsername(username);
        dto.setPassword(password);
        dto.setMail(mail);
        dto.setCode(code);
        return dto;
    }

}
