package com.cat.simple.form.controller;

import com.cat.common.model.page.PageResult;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupTemplateVO;
import com.cat.simple.form.model.vo.DynamicFormFieldTemplateVO;
import com.cat.simple.form.service.DynamicFormFieldGroupTemplateService;
import com.cat.simple.form.service.DynamicFormFieldTemplateService;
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
 * 字段模板与字段分组模板 Controller L1 Web 切片测试
 */
@CatWebMvcTest(controllers = {
        DynamicFormFieldTemplateController.class,
        DynamicFormFieldGroupTemplateController.class
})
@DisplayName("动态表单模板库 Controller Web 切片测试")
class DynamicFormTemplateControllersWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DynamicFormFieldTemplateService fieldTemplateService;

    @MockitoBean
    private DynamicFormFieldGroupTemplateService groupTemplateService;

    @Test
    @DisplayName("未登录访问模板库接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/dynamicFormFieldTemplate/info").param("id", "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(fieldTemplateService, groupTemplateService);
    }

    @Test
    @DisplayName("字段模板与分组模板全部接口应正确校验入参并路由至服务层")
    void allTemplateEndpointsShouldValidateAndRouteCorrectly() throws Exception {
        when(fieldTemplateService.add(any())).thenReturn(1);
        when(fieldTemplateService.info(1)).thenReturn(new DynamicFormFieldTemplateVO().setId(1).setTitle("T1"));
        when(fieldTemplateService.queryPage(any())).thenReturn(PageResult.of(List.of(), 0L, 1L, 10L));

        mockMvc.perform(post("/dynamicFormFieldTemplate/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"fieldTemplate\":\"{}\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/dynamicFormFieldTemplate/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"T1\",\"fieldTemplate\":\"{}\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));

        mockMvc.perform(post("/dynamicFormFieldTemplate/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":1,\"title\":\"T1\",\"fieldTemplate\":\"{}\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/dynamicFormFieldTemplate/info")
                        .param("id", "1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("T1"));

        mockMvc.perform(post("/dynamicFormFieldTemplate/queryPage")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/dynamicFormFieldTemplate/remove")
                        .param("id", "1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(fieldTemplateService).delete(1);

        when(groupTemplateService.add(any())).thenReturn(2);
        when(groupTemplateService.info(2)).thenReturn(new DynamicFormFieldGroupTemplateVO().setId(2).setTitle("G1"));
        when(groupTemplateService.queryPage(any())).thenReturn(PageResult.of(List.of(), 0L, 1L, 10L));

        mockMvc.perform(post("/dynamicFormFieldGroupTemplate/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"G1\",\"fieldsTemplate\":\"[]\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(2));

        mockMvc.perform(post("/dynamicFormFieldGroupTemplate/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":2,\"title\":\"G1\",\"fieldsTemplate\":\"[]\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/dynamicFormFieldGroupTemplate/info")
                        .param("id", "2")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("G1"));

        mockMvc.perform(post("/dynamicFormFieldGroupTemplate/queryPage")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/dynamicFormFieldGroupTemplate/remove")
                        .param("id", "2")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(groupTemplateService).delete(2);
    }

}
