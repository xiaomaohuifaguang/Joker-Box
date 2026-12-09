package com.cat.simple.auth.controller;

import com.cat.common.security.model.LoginUser;
import com.cat.simple.auth.model.vo.CurrentUserVO;
import com.cat.simple.auth.service.AuthService;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AuthController L1 Web 切片测试：验证白名单放行、受保护接口 401 拦截与全部认证接口契约。
 */
@CatWebMvcTest(controllers = AuthController.class)
@DisplayName("AuthController Web 切片测试")
class AuthControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @Test
    @DisplayName("白名单接口（登录、发验证码、注册、头像）未登录应放行，参数缺失返回 400")
    void whitelistEndpointsShouldBeAccessibleAnonymously() throws Exception {
        when(authService.login(any())).thenReturn("jwt-token-abc");

        // 缺少密码返回 400（证明白名单已放行到 Controller 参数校验）
        mockMvc.perform(post("/auth/getToken")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "alice"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/auth/getToken")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "alice", "password": "Password123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("jwt-token-abc"));

        mockMvc.perform(post("/auth/mailCode").param("mail", "alice@example.com"))
                .andExpect(status().isOk());
        verify(authService).sendMailCode("alice@example.com");

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "alice", "password": "Password123", "mail": "alice@example.com", "code": "123456"}
                                """))
                .andExpect(status().isOk());
        verify(authService).register(any());

        mockMvc.perform(get("/auth/avatar").param("userId", "1"))
                .andExpect(status().isOk());
        verify(authService).downloadAvatar(eq(1), any());
    }

    @Test
    @DisplayName("受保护接口未登录应返回 401")
    void protectedEndpointsShouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/auth/userInfo"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("已登录访问个人资料、改密、登出、头像上传与令牌校验接口应正确委派")
    void authenticatedEndpointsShouldRouteAndSerializeCorrectly() throws Exception {
        CurrentUserVO currentVo = new CurrentUserVO();
        currentVo.setUserId(1001);
        currentVo.setUsername("alice");
        currentVo.setPhone(13800138000L);
        when(authService.currentUserInfo()).thenReturn(currentVo);

        LoginUser loginUser = TestSecuritySupport.defaultUser();
        when(authService.verifyToken("valid-jwt")).thenReturn(loginUser);
        when(authService.verifyToken("expired-jwt")).thenReturn(null);

        mockMvc.perform(get("/auth/userInfo").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("alice"))
                .andExpect(jsonPath("$.data.phone").isString())
                .andExpect(jsonPath("$.data.phone").value("13800138000"));

        mockMvc.perform(post("/auth/getLoginUserByToken")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token": "valid-jwt"}
                                """)
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.userId").value(1001));

        mockMvc.perform(post("/auth/getLoginUserByToken")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token": "expired-jwt"}
                                """)
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(401));

        mockMvc.perform(post("/auth/changePassword")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"oldPassword": "OldPass123", "newPassword": "NewPass456"}
                                """)
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());
        verify(authService).changePassword(any());

        mockMvc.perform(post("/auth/updateUserInfo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nickname": "新昵称", "sex": "女"}
                                """)
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());
        verify(authService).updateProfile(any());

        MockMultipartFile avatarFile = new MockMultipartFile(
                "uploadFile", "avatar.png", MediaType.IMAGE_PNG_VALUE, "img".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/auth/avatarUpload").file(avatarFile).with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());
        verify(authService).uploadAvatar(any());

        mockMvc.perform(post("/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer valid-jwt")
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());
        verify(authService).logout("Bearer valid-jwt");
    }

}
