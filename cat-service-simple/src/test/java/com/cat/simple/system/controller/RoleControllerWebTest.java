package com.cat.simple.system.controller;

import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.service.RoleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RoleController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = RoleController.class)
@DisplayName("RoleController Web 切片测试")
class RoleControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RoleService roleService;

    @Test
    @DisplayName("未登录访问角色接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/role/selector"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(roleService);
    }

    @Test
    @DisplayName("角色查询、详情、选择器与权限树 GET/POST 接口应正确路由")
    void queryEndpointsShouldRouteCorrectly() throws Exception {
        RoleVO vo = new RoleVO();
        vo.setId(3);
        vo.setName("运营");
        when(roleService.queryPage(any())).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));
        when(roleService.info(3)).thenReturn(vo);
        when(roleService.selector()).thenReturn(List.of(new SelectOption(3, "运营")));
        when(roleService.apiPathTree(null)).thenReturn(List.of(new ApiPathServerTreeVO("joker-box", List.of())));
        when(roleService.apiPathTree(3)).thenReturn(List.of(new ApiPathServerTreeVO("joker-box", List.of())));

        mockMvc.perform(post("/role/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].name").value("运营"));

        mockMvc.perform(get("/role/info").param("roleId", "3").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(3));

        mockMvc.perform(get("/role/selector").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].value").value("运营"));

        mockMvc.perform(get("/role/apiPathTree").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].server").value("joker-box"));

        mockMvc.perform(get("/role/apiPathTreeWithRole").param("roleId", "3").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].server").value("joker-box"));
    }

    @Test
    @DisplayName("新增、保存、删除与销毁接口应正确校验并委派给 Service")
    void mutationEndpointsShouldValidateAndDelegate() throws Exception {
        RoleVO created = new RoleVO();
        created.setId(5);
        created.setName("测试角色");
        when(roleService.add("测试角色", 2)).thenReturn(created);

        mockMvc.perform(post("/role/add").param("roleName", "   ").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/role/add")
                        .param("roleName", "测试角色")
                        .param("withRole", "2")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(5));

        mockMvc.perform(post("/role/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role": {"id": 5, "name": "新角色名", "admin": "0"}, "permissionIds": [1, 2]}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(roleService).save(any());

        mockMvc.perform(post("/role/delete").param("roleId", "5").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(roleService).delete(5);

        mockMvc.perform(post("/role/destroy").param("roleId", "5").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(roleService).destroy(5);
    }

    @Test
    @DisplayName("allow 接口放行应返回 200，拒绝应返回业务错误码 -1")
    void allowEndpointShouldReturn200OrErrorCode() throws Exception {
        when(roleService.allow(List.of(1), "joker-box", "/user/userInfo")).thenReturn(true);
        when(roleService.allow(List.of(2), "joker-box", "/user/delete")).thenReturn(false);

        mockMvc.perform(post("/role/allow")
                        .param("server", "joker-box")
                        .param("path", "/user/userInfo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[1]")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(post("/role/allow")
                        .param("server", "joker-box")
                        .param("path", "/user/delete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[2]")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value((int) HttpResultStatus.ERROR.code()));
    }

}
