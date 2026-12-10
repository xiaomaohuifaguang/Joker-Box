package com.cat.simple.codetable.controller;

import com.cat.common.model.page.PageResult;
import com.cat.simple.codetable.model.vo.CodeOptionVO;
import com.cat.simple.codetable.model.vo.CodeTableVO;
import com.cat.simple.codetable.service.CodeTableService;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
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
 * CodeTableController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = CodeTableController.class)
@DisplayName("CodeTableController Web 切片测试")
class CodeTableControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CodeTableService codeTableService;

    @Test
    @DisplayName("未登录访问码表选项接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/code-table/options").param("code", "gender"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(codeTableService);
    }

    @Test
    @DisplayName("码表全部接口应正确校验入参并路由到服务层")
    void allEndpointsShouldValidateAndRouteCorrectly() throws Exception {
        CodeTableVO vo = new CodeTableVO();
        vo.setId("t1");
        vo.setCode("gender");
        vo.setName("性别");
        vo.setTree("0");
        vo.setStatus("1");

        CodeOptionVO option = new CodeOptionVO().setLabel("男").setValue("1");

        when(codeTableService.page(any())).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));
        when(codeTableService.addTable(any())).thenReturn(vo);
        when(codeTableService.updateTable(any())).thenReturn(vo);
        when(codeTableService.detailTable("t1")).thenReturn(vo);
        when(codeTableService.options("gender")).thenReturn(List.of(option));

        // 参数校验失败应返回 400
        mockMvc.perform(post("/code-table/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code": "123bad", "name": "性别", "tree": "0", "status": "1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/code-table/page")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(post("/code-table/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code": "gender", "name": "性别", "tree": "0", "status": "1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("gender"));

        mockMvc.perform(post("/code-table/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": "t1", "code": "gender", "name": "性别", "tree": "0", "status": "1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("t1"));

        mockMvc.perform(get("/code-table/detail")
                        .param("id", "t1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("性别"));

        mockMvc.perform(get("/code-table/options")
                        .param("code", "gender")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].value").value("1"));

        mockMvc.perform(post("/code-table/delete")
                        .param("id", "t1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(codeTableService).deleteTable("t1");
    }

}
