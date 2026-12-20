package com.cat.simple.log.aspect;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResult;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.simple.log.config.WebLogProperties;
import com.cat.simple.log.model.entity.WebLogDO;
import com.cat.simple.log.service.WebLogService;
import com.cat.simple.support.TestSecuritySupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WebLogAspect L1 纯单元测试：验证敏感字段递归脱敏、登录响应整段脱敏、路径排除与异常记录。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("WebLogAspect 审计日志切面单元测试")
class WebLogAspectTest {

    @Mock
    private WebLogService webLogService;

    private WebLogProperties properties;
    private WebLogAspect aspect;

    @BeforeEach
    void setUp() {
        properties = new WebLogProperties();
        aspect = new WebLogAspect(webLogService, properties, new ObjectMapper(), Runnable::run);
    }

    @AfterEach
    void tearDown() {
        MDC.remove(TraceIdFilter.MDC_KEY);
        RequestContextHolder.resetRequestAttributes();
        TestSecuritySupport.clear();
    }

    @Test
    @DisplayName("应递归脱敏请求与响应中的敏感字段、Bearer 字符串与文件参数，并记录真实 IP、操作人与 traceId")
    void shouldRedactSensitiveFieldsAndRecordClientIpAndUserId() throws Throwable {
        // given
        MDC.put(TraceIdFilter.MDC_KEY, "trace-aspect-001");
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/changePassword");
        request.setServletPath("/auth/changePassword");
        request.addHeader("X-Forwarded-For", "10.1.2.3, 192.168.1.1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", "alice");
        body.put("oldPassword", "OldSecret123");
        body.put("new_password", "NewSecret456");
        body.put("nested", Map.of("api_key", "raw-api-key", "note", "ok"));
        MockMultipartFile file = new MockMultipartFile("file", "demo.png", "image/png", "1234".getBytes(StandardCharsets.UTF_8));

        ProceedingJoinPoint pjp = mockJoinPoint("AuthController", "changePassword",
                new Object[]{body, "Bearer raw-jwt-token", file},
                Map.of("username", "alice", "token", "issued-secret-token"));

        // when
        aspect.doAround(pjp);

        // then
        ArgumentCaptor<WebLogDO> captor = ArgumentCaptor.forClass(WebLogDO.class);
        verify(webLogService).save(captor.capture());
        WebLogDO saved = captor.getValue();

        assertThat(saved.getReqPath()).isEqualTo("/auth/changePassword");
        assertThat(saved.getRemoteAddr()).isEqualTo("10.1.2.3");
        assertThat(saved.getUserId()).isEqualTo("1001");
        assertThat(saved.getTraceId()).isEqualTo("trace-aspect-001");
        assertThat(saved.getReqArgs())
                .contains("alice", "demo.png", "******")
                .doesNotContain("OldSecret123", "NewSecret456", "raw-api-key", "raw-jwt-token");
        assertThat(saved.getRepArgs())
                .contains("alice", "******")
                .doesNotContain("issued-secret-token");
    }

    @Test
    @DisplayName("登录接口 /auth/getToken 的整个响应体应直接脱敏为 ******")
    void shouldRedactWholeResponseBodyForGetTokenEndpoint() throws Throwable {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/getToken");
        request.setServletPath("/auth/getToken");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        ProceedingJoinPoint pjp = mockJoinPoint("AuthController", "getToken",
                new Object[]{Map.of("username", "alice", "password", "MyPass123")},
                HttpResult.back("eyJhbGciOiJIUzI1NiJ9.secret"));

        aspect.doAround(pjp);

        ArgumentCaptor<WebLogDO> captor = ArgumentCaptor.forClass(WebLogDO.class);
        verify(webLogService).save(captor.capture());
        assertThat(captor.getValue().getReqArgs()).doesNotContain("MyPass123");
        assertThat(captor.getValue().getRepArgs()).isEqualTo("******");
    }

    @Test
    @DisplayName("命中 excludePaths 或关闭开关时应跳过采集，不落库")
    void shouldSkipExcludedPathsAndDisabledConfig() throws Throwable {
        MockHttpServletRequest excludedReq = new MockHttpServletRequest("POST", "/webLog/queryPage");
        excludedReq.setServletPath("/webLog/queryPage");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(excludedReq));

        ProceedingJoinPoint pjp1 = mock(ProceedingJoinPoint.class);
        when(pjp1.proceed()).thenReturn("ok");
        assertThat(aspect.doAround(pjp1)).isEqualTo("ok");

        // 关闭开关
        properties.setEnabled(false);
        MockHttpServletRequest normalReq = new MockHttpServletRequest("GET", "/user/userInfo");
        normalReq.setServletPath("/user/userInfo");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(normalReq));

        ProceedingJoinPoint pjp2 = mock(ProceedingJoinPoint.class);
        when(pjp2.proceed()).thenReturn("ok2");
        assertThat(aspect.doAround(pjp2)).isEqualTo("ok2");

        verifyNoInteractions(webLogService);
    }

    @Test
    @DisplayName("控制器抛出异常时应原样重抛，同时记录异常摘要")
    void shouldRecordExceptionSummaryAndRethrow() throws Throwable {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/user/delete");
        request.setServletPath("/user/delete");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        Signature sig = mock(Signature.class);
        when(sig.getDeclaringTypeName()).thenReturn("UserController");
        when(sig.getName()).thenReturn("delete");
        when(pjp.getSignature()).thenReturn(sig);
        when(pjp.getArgs()).thenReturn(new Object[]{1});
        when(pjp.proceed()).thenThrow(new BaseBusinessException("超级管理员账号不允许删除"));

        assertThatThrownBy(() -> aspect.doAround(pjp))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("超级管理员账号不允许删除");

        ArgumentCaptor<WebLogDO> captor = ArgumentCaptor.forClass(WebLogDO.class);
        verify(webLogService).save(captor.capture());
        assertThat(captor.getValue().getRepArgs()).isEqualTo("BaseBusinessException: 超级管理员账号不允许删除");
    }

    private static ProceedingJoinPoint mockJoinPoint(String className,
                                                     String methodName,
                                                     Object[] args,
                                                     Object returnValue) throws Throwable {
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        Signature sig = mock(Signature.class);
        when(sig.getDeclaringTypeName()).thenReturn(className);
        when(sig.getName()).thenReturn(methodName);
        when(pjp.getSignature()).thenReturn(sig);
        when(pjp.getArgs()).thenReturn(args);
        when(pjp.proceed()).thenReturn(returnValue);
        return pjp;
    }

}
