package com.cat.simple.system.config;

import com.cat.common.security.config.SecurityProperties;
import com.cat.simple.system.model.dto.ApiPathSaveDTO;
import com.cat.simple.system.service.ApiPathService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ApiPathScanner L1 纯单元测试：验证 PathPattern/AntPathMatcher 双兼容、包前缀过滤、去重、元信息提取与白名单匹配。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ApiPathScanner 接口扫描器单元测试")
class ApiPathScannerTest {

    @Mock
    private RequestMappingHandlerMapping handlerMapping;

    @Mock
    private ApiPathService apiPathService;

    @Test
    @DisplayName("应同时兼容 PathPattern 与 AntPathMatcher 路由，正确提取 @Tag/@Operation、去重并匹配白名单")
    void scanShouldSupportBothPatternStrategiesExtractMetadataDeduplicateAndMatchWhitelist() throws Exception {
        // given
        SampleController controller = new SampleController();
        Method loginMethod = SampleController.class.getMethod("login");
        Method detailMethod = SampleController.class.getMethod("detail");
        Method plainMethod = SampleController.class.getMethod("plainAction");

        // 模拟 ant_path_matcher 策略（getPathPatternsCondition() == null）
        RequestMappingInfo.BuilderConfiguration antConfig = new RequestMappingInfo.BuilderConfiguration();
        antConfig.setPatternParser(null);

        Map<RequestMappingInfo, HandlerMethod> mappings = new LinkedHashMap<>();
        // 1. AntPathMatcher 路由 + 白名单命中
        mappings.put(
                RequestMappingInfo.paths("/auth/getToken").methods(RequestMethod.POST).options(antConfig).build(),
                new HandlerMethod(controller, loginMethod)
        );
        // 2. 同路径多 HTTP 方法去重（GET 与 POST 共用 /demo/detail）
        mappings.put(
                RequestMappingInfo.paths("/demo/detail").methods(RequestMethod.GET).options(antConfig).build(),
                new HandlerMethod(controller, detailMethod)
        );
        mappings.put(
                RequestMappingInfo.paths("/demo/detail").methods(RequestMethod.POST).build(),
                new HandlerMethod(controller, detailMethod)
        );
        // 3. 无 @Operation 时回退到方法名，支持 Ant 通配符白名单
        mappings.put(
                RequestMappingInfo.paths("/public/ping").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, plainMethod)
        );
        // 4. 非 com.cat 包（如 JDK 类模拟外部包）应被过滤
        mappings.put(
                RequestMappingInfo.paths("/external/ignored").methods(RequestMethod.GET).build(),
                new HandlerMethod("externalBean", String.class.getMethod("toString"))
        );

        when(handlerMapping.getHandlerMethods()).thenReturn(mappings);

        SecurityProperties securityProperties = new SecurityProperties();
        securityProperties.setWhitelist(List.of("/auth/getToken", "/public/**"));

        ApiPathSyncProperties syncProperties = new ApiPathSyncProperties();
        syncProperties.setBasePackages(List.of("com.cat"));

        ApiPathScanner scanner = new ApiPathScanner(
                handlerMapping, securityProperties, syncProperties, apiPathService, "joker-box");

        // when
        List<ApiPathSaveDTO> result = scanner.scan();

        // then
        assertThat(result).hasSize(3);

        ApiPathSaveDTO loginApi = findByPath(result, "/auth/getToken");
        assertThat(loginApi.getGroupName()).isEqualTo("示例分组");
        assertThat(loginApi.getName()).isEqualTo("账号登录");
        assertThat(loginApi.getWhiteList()).isEqualTo("1");

        ApiPathSaveDTO detailApi = findByPath(result, "/demo/detail");
        assertThat(detailApi.getGroupName()).isEqualTo("示例分组");
        assertThat(detailApi.getName()).isEqualTo("查询详情");
        assertThat(detailApi.getWhiteList()).isEqualTo("0");

        ApiPathSaveDTO pingApi = findByPath(result, "/public/ping");
        assertThat(pingApi.getGroupName()).isEqualTo("示例分组");
        assertThat(pingApi.getName()).isEqualTo("plainAction");
        assertThat(pingApi.getWhiteList()).isEqualTo("1");
    }

    @Test
    @DisplayName("syncCurrentServer 应调用 ApiPathService.saveBatch 并返回同步条数")
    void syncCurrentServerShouldDelegateToApiPathServiceAndReturnCount() throws Exception {
        // given
        SampleController controller = new SampleController();
        Map<RequestMappingInfo, HandlerMethod> mappings = Map.of(
                RequestMappingInfo.paths("/demo/detail").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, SampleController.class.getMethod("detail"))
        );
        when(handlerMapping.getHandlerMethods()).thenReturn(mappings);

        ApiPathScanner scanner = new ApiPathScanner(
                handlerMapping, new SecurityProperties(), new ApiPathSyncProperties(), apiPathService, "joker-box");

        // when
        int count = scanner.syncCurrentServer();

        // then
        assertThat(count).isEqualTo(1);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ApiPathSaveDTO>> captor = ArgumentCaptor.forClass(List.class);
        verify(apiPathService).saveBatch(eq("joker-box"), captor.capture());
        assertThat(captor.getValue())
                .hasSize(1)
                .first()
                .satisfies(item -> {
                    assertThat(item.getPath()).isEqualTo("/demo/detail");
                    assertThat(item.getGroupName()).isEqualTo("示例分组");
                    assertThat(item.getName()).isEqualTo("查询详情");
                    assertThat(item.getWhiteList()).isEqualTo("0");
                });
    }

    private static ApiPathSaveDTO findByPath(List<ApiPathSaveDTO> list, String path) {
        return list.stream()
                .filter(item -> path.equals(item.getPath()))
                .findFirst()
                .orElseThrow();
    }

    @Tag(name = "示例分组")
    static class SampleController {

        @Operation(summary = "账号登录")
        public void login() {
        }

        @Operation(summary = "查询详情")
        public void detail() {
        }

        public void plainAction() {
        }
    }

}
