package com.cat.simple.codetable.controller;

import com.cat.simple.codetable.model.vo.CodeItemVO;
import com.cat.simple.codetable.model.vo.CodeOptionVO;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CodeItemController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = CodeItemController.class)
@DisplayName("CodeItemController Web 切片测试")
class CodeItemControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CodeTableService codeTableService;

    @Test
    @DisplayName("未登录访问码表项列表应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(post("/code-item/list")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tableId": "t1"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(codeTableService);
    }

    @Test
    @DisplayName("码表项全部接口应校验入参并正确路由")
    void allEndpointsShouldValidateAndRouteCorrectly() throws Exception {
        CodeItemVO item = new CodeItemVO();
        item.setId("i1");
        item.setTableId("t1");
        item.setLabel("男");
        item.setValue("1");
        item.setStatus("1");

        CodeOptionVO option = new CodeOptionVO().setLabel("男").setValue("1");

        when(codeTableService.listItems(any())).thenReturn(List.of(item));
        when(codeTableService.addItem(any())).thenReturn(item);
        when(codeTableService.updateItem(any())).thenReturn(item);
        when(codeTableService.treeItems(any())).thenReturn(List.of(option));

        // 缺少 tableId 应返回 400
        mockMvc.perform(post("/code-item/list")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/code-item/list")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tableId": "t1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("i1"));

        mockMvc.perform(post("/code-item/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tableId": "t1", "label": "男", "value": "1", "status": "1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.value").value("1"));

        mockMvc.perform(post("/code-item/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": "i1", "tableId": "t1", "label": "男性", "value": "1", "status": "1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("i1"));

        mockMvc.perform(post("/code-item/tree")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tableId": "t1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].label").value("男"));

        mockMvc.perform(post("/code-item/delete")
                        .param("id", "i1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(codeTableService).deleteItem("i1");
    }

}
