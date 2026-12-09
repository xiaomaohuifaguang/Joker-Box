package com.cat.simple.system.controller;

import com.cat.common.model.page.PageResult;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.MenuTreeVO;
import com.cat.simple.system.model.vo.MenuVO;
import com.cat.simple.system.service.MenuService;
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
 * MenuController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = MenuController.class)
@DisplayName("MenuController Web 切片测试")
class MenuControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MenuService menuService;

    @Test
    @DisplayName("未登录访问菜单接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/menu/menuTree"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(menuService);
    }

    @Test
    @DisplayName("菜单树、详情、分页与已选菜单查询接口应正确路由并使用默认 menuType")
    void queryEndpointsShouldRouteAndApplyDefaults() throws Exception {
        MenuVO vo = new MenuVO();
        vo.setId(10);
        vo.setName("系统管理");
        MenuTreeVO treeNode = new MenuTreeVO();
        treeNode.setId(10);
        treeNode.setName("系统管理");

        when(menuService.info(10)).thenReturn(vo);
        when(menuService.queryPage(any())).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));
        when(menuService.queryAllByAuth(-2)).thenReturn(List.of(treeNode));
        when(menuService.queryAll(-1)).thenReturn(List.of(treeNode));
        when(menuService.queryMenuChoose(2, -1)).thenReturn(List.of(10));
        when(menuService.apiPathTree(10)).thenReturn(List.of(new ApiPathServerTreeVO("joker-box", List.of())));

        mockMvc.perform(get("/menu/info").param("id", "10").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("系统管理"));

        mockMvc.perform(post("/menu/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/menu/menuTree").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(10));
        verify(menuService).queryAllByAuth(-2);

        mockMvc.perform(get("/menu/menuTreeAll").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(10));
        verify(menuService).queryAll(-1);

        mockMvc.perform(get("/menu/menuChoose").param("roleId", "2").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0]").value(10));

        mockMvc.perform(get("/menu/apiPathTreeWithMenu").param("menuId", "10").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].server").value("joker-box"));
    }

    @Test
    @DisplayName("新增、修改、保存与删除菜单接口应校验必填项并委派 Service")
    void mutationEndpointsShouldValidateAndDelegate() throws Exception {
        when(menuService.add(any())).thenReturn(15);

        // 缺少必填 name/path 应返回 400
        mockMvc.perform(post("/menu/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/menu/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "用户管理", "path": "/system/user", "menuType": -1}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(15));

        mockMvc.perform(post("/menu/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": 15, "name": "用户中心", "path": "/system/user"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(menuService).update(any());

        mockMvc.perform(post("/menu/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"menu": {"id": 15, "name": "用户中心", "path": "/system/user"}, "apiPathTree": []}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(menuService).save(any());

        mockMvc.perform(post("/menu/remove").param("id", "15").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(menuService).remove(15);
    }

}
