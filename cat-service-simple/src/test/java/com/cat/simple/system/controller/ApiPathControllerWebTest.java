package com.cat.simple.system.controller;

import com.cat.common.model.Cascade;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.config.ApiPathScanner;
import com.cat.simple.system.model.vo.ApiPathVO;
import com.cat.simple.system.service.ApiPathService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ApiPathController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = ApiPathController.class)
@DisplayName("ApiPathController Web 切片测试")
class ApiPathControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ApiPathService apiPathService;

    @MockitoBean
    private ApiPathScanner apiPathScanner;

    @Test
    @DisplayName("未登录访问 API 路径管理接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/apiPath/cascadeServerGroup"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(apiPathService, apiPathScanner);
    }

    @Test
    @DisplayName("同步、保存、更新、分页、详情、选择器与级联接口应正确校验并路由")
    void allEndpointsShouldValidateAndRouteCorrectly() throws Exception {
        ApiPathVO vo = new ApiPathVO();
        vo.setServer("joker-box");
        vo.setPath("/user/userInfo");
        vo.setWhiteList("0");

        when(apiPathScanner.syncCurrentServer()).thenReturn(42);
        when(apiPathService.queryPage(any())).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));
        when(apiPathService.info("joker-box", "/user/userInfo")).thenReturn(vo);
        when(apiPathService.selector(null)).thenReturn(List.of(new SelectOption("joker-box", "joker-box")));
        when(apiPathService.cascadeServerGroup()).thenReturn(List.of(new Cascade().setValue("joker-box").setLabel("joker-box")));

        mockMvc.perform(post("/apiPath/sync").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(42));

        mockMvc.perform(post("/apiPath/saveBatch")
                        .param("server", "joker-box")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [{"path": "/user/userInfo", "whiteList": "0", "name": "用户详情", "groupName": "用户管理"}]
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(apiPathService).saveBatch(eq("joker-box"), any());

        mockMvc.perform(post("/apiPath/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"server": "joker-box", "path": "/user/userInfo", "whiteList": "1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(apiPathService).update(any());

        // 非法 whiteList 应触发 @Pattern 校验返回 400
        mockMvc.perform(post("/apiPath/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"server": "joker-box", "path": "/user/userInfo", "whiteList": "9"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/apiPath/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/apiPath/info")
                        .param("server", "joker-box")
                        .param("path", "/user/userInfo")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.path").value("/user/userInfo"));

        mockMvc.perform(get("/apiPath/selector").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].value").value("joker-box"));

        mockMvc.perform(get("/apiPath/cascadeServerGroup").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].value").value("joker-box"));
    }

}
