package com.cat.simple.system.controller;

import com.cat.common.model.page.PageResult;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.PermissionNavTreeVO;
import com.cat.simple.system.model.vo.PermissionRouteVO;
import com.cat.simple.system.model.vo.PermissionTreeVO;
import com.cat.simple.system.model.vo.PermissionVO;
import com.cat.simple.system.model.vo.RolePermissionChooseVO;
import com.cat.simple.system.model.vo.UserAccessVO;
import com.cat.simple.system.service.PermissionService;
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
 * PermissionController L1 Web 切片测试：覆盖 myAccess 白名单匿名放行、受保护接口 401、Query Params 与全部 12 条静态路由。
 */
@CatWebMvcTest(controllers = PermissionController.class)
@DisplayName("PermissionController Web 切片测试")
class PermissionControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PermissionService permissionService;

    @Test
    @DisplayName("myAccess 匿名放行且响应不含 superAdmin 字段；受保护管理接口未登录返回 401")
    void myAccessShouldAllowAnonymousAndExcludeSuperAdmin() throws Exception {
        PermissionNavTreeVO nav = new PermissionNavTreeVO();
        nav.setId(1);
        nav.setType("MENU");
        nav.setName("首页");
        nav.setPath("/");
        nav.setDescription("首页描述");

        PermissionRouteVO route = new PermissionRouteVO();
        route.setId(1);
        route.setType("MENU");
        route.setPath("/");
        route.setActiveMenu("/");
        route.setIcon("Home");

        UserAccessVO access = new UserAccessVO("FRONT", List.of(nav), List.of(route), List.of());
        when(permissionService.myAccess("FRONT")).thenReturn(access);

        mockMvc.perform(get("/permission/myAccess"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scope").value("FRONT"))
                .andExpect(jsonPath("$.data.superAdmin").doesNotExist())
                .andExpect(jsonPath("$.data.buttonCodes").doesNotExist())
                .andExpect(jsonPath("$.data.actionCodes").isArray())
                .andExpect(jsonPath("$.data.menus[0].description").value("首页描述"))
                .andExpect(jsonPath("$.data.routes[0].icon").value("Home"));

        mockMvc.perform(get("/permission/tree"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    @DisplayName("查询类接口（tree/info/queryPage/apiPathTree/roleChoose）应正确路由并序列化 effectiveEnabled")
    void queryEndpointsShouldRouteAndSerializeFields() throws Exception {
        PermissionVO vo = new PermissionVO();
        vo.setId(2);
        vo.setName("权限管理");
        PermissionTreeVO treeVO = new PermissionTreeVO();
        treeVO.setId(2);
        treeVO.setName("权限管理");
        treeVO.setEffectiveEnabled(true);

        when(permissionService.tree("ADMIN", true)).thenReturn(List.of(treeVO));
        when(permissionService.info(2)).thenReturn(vo);
        when(permissionService.queryPage(any())).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));
        when(permissionService.apiPathTree(2)).thenReturn(List.of(new ApiPathServerTreeVO("joker-box", List.of())));
        when(permissionService.roleChoose(3, "ADMIN")).thenReturn(new RolePermissionChooseVO(List.of(2), List.of(1)));

        mockMvc.perform(get("/permission/tree").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].effectiveEnabled").value(true));

        mockMvc.perform(get("/permission/info").param("id", "2").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("权限管理"));

        mockMvc.perform(post("/permission/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/permission/apiPathTree").param("permissionId", "2").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].server").value("joker-box"));

        mockMvc.perform(get("/permission/roleChoose").param("roleId", "3").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkedIds[0]").value(2))
                .andExpect(jsonPath("$.data.halfCheckedIds[0]").value(1));
    }

    @Test
    @DisplayName("写操作接口（add/update/save/batchSort/toggleStatus/remove）应正确校验参数与 Query Params")
    void mutationEndpointsShouldValidateAndDelegate() throws Exception {
        when(permissionService.add(any())).thenReturn(15);

        mockMvc.perform(post("/permission/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/permission/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type": "MENU", "name": "权限管理", "path": "/console/permission-manager"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(15));

        mockMvc.perform(post("/permission/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": 15, "type": "MENU", "name": "权限管理", "path": "/console/permission-manager"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(permissionService).update(any());

        mockMvc.perform(post("/permission/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"permission": {"id": 15, "type": "MENU", "name": "权限管理", "path": "/console/permission-manager"}, "apiPathTree": []}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(permissionService).save(any());

        mockMvc.perform(post("/permission/batchSort")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items": [{"id": 15, "parentId": 0, "sort": 1}]}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(permissionService).batchSort(any());

        mockMvc.perform(post("/permission/toggleStatus")
                        .param("id", "15")
                        .param("status", "0")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(permissionService).toggleStatus(15, "0");

        mockMvc.perform(post("/permission/remove")
                        .param("id", "15")
                        .param("cascadeActions", "true")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(permissionService).remove(15, true);
    }

    @Test
    @DisplayName("batchSort 缺少 items 应返回 400 且不调用 Service")
    void batchSortNullItemsShouldReturn400() throws Exception {
        mockMvc.perform(post("/permission/batchSort")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(permissionService);
    }

}
