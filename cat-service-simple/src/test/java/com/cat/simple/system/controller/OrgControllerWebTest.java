package com.cat.simple.system.controller;

import com.cat.common.model.page.PageResult;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.model.vo.OrgDisplayVO;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.service.OrgService;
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
 * OrgController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = OrgController.class)
@DisplayName("OrgController Web 切片测试")
class OrgControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrgService orgService;

    @Test
    @DisplayName("未登录访问机构树应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/org/getOrgTree"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(orgService);
    }

    @Test
    @DisplayName("机构增删改查与机构树全部接口应校验入参并正确路由")
    void allEndpointsShouldValidateAndRouteCorrectly() throws Exception {
        OrgVO vo = new OrgVO();
        vo.setId(10);
        vo.setName("研发部");
        OrgTreeVO tree = new OrgTreeVO().setId(-1).setName("全部");

        when(orgService.add(any())).thenReturn(10);
        when(orgService.info(10)).thenReturn(vo);
        when(orgService.queryPage(any())).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));
        when(orgService.getOrgTree()).thenReturn(tree);
        when(orgService.selectorInitByIds(List.of(10))).thenReturn(List.of(
                new OrgDisplayVO().setId(10).setName("研发部").setFullPath("研发部").setDeleted(false)));

        // 缺少必填 name 应返回 400
        mockMvc.perform(post("/org/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/org/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"parentId": -1, "name": "研发部"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(10));

        mockMvc.perform(post("/org/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": 10, "parentId": -1, "name": "技术中心"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(orgService).update(any());

        mockMvc.perform(get("/org/info").param("id", "10").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("研发部"));

        mockMvc.perform(post("/org/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/org/getOrgTree").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("全部"));

        mockMvc.perform(post("/org/selectorInitByIds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[10]")
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].fullPath").value("研发部"));

        mockMvc.perform(post("/org/remove").param("id", "10").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(orgService).remove(10);
    }

}
