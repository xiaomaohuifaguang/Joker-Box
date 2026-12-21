package com.cat.simple.form.controller;

import com.cat.common.model.page.PageResult;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.exception.FormValidationException;
import com.cat.simple.form.field.model.FieldTypeDescriptor;
import com.cat.simple.form.model.vo.DynamicFormInstanceVO;
import com.cat.simple.form.model.vo.DynamicFormPublishedVersionVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DynamicFormController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = DynamicFormController.class)
@Import(FormExceptionHandler.class)
@DisplayName("DynamicFormController Web 切片测试")
class DynamicFormControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DynamicFormService dynamicFormService;

    @Test
    @DisplayName("未登录访问动态表单接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/dynamicForm/publishedForms"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(dynamicFormService);
    }

    @Test
    @DisplayName("全部 11 个动态表单及实例接口应正确校验入参并路由至服务层")
    void allEndpointsShouldValidateAndRouteCorrectly() throws Exception {
        when(dynamicFormService.add(any())).thenReturn("f1");
        when(dynamicFormService.info("f1", "1", false)).thenReturn(new DynamicFormVO().setId("f1").setName("请假单"));
        when(dynamicFormService.info("f1", "1", true)).thenReturn(new DynamicFormVO().setId("f1").setName("请假单-动态默认"));
        when(dynamicFormService.listFieldTypes()).thenReturn(List.of(
                new FieldTypeDescriptor(DynamicFormFieldType.CUSTOM, "ORG_SELECTOR", "CUSTOM", "部门选择器",
                        java.util.Map.of(), List.of(), List.of())));
        when(dynamicFormService.executeCustomAction(any())).thenReturn(java.util.Map.of("ok", true));
        when(dynamicFormService.queryPage(any())).thenReturn(PageResult.of(List.of(), 0L, 1L, 10L));
        when(dynamicFormService.deploy("f1")).thenReturn("1");
        when(dynamicFormService.submit(any())).thenReturn("inst-1");
        when(dynamicFormService.publishedForms("f1"))
                .thenReturn(List.of(new DynamicFormPublishedVersionVO().setFormId("f1").setLatestVersion("1")));
        when(dynamicFormService.queryPageInstance(any()))
                .thenReturn(PageResult.of(List.of(new DynamicFormInstanceVO().setId("inst-1")), 1L, 1L, 10L));
        when(dynamicFormService.infoInstance("inst-1"))
                .thenReturn(new DynamicFormVO().setId("f1").setFormInstanceId("inst-1"));

        // 空名称校验失败返回 400
        mockMvc.perform(post("/dynamicForm/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/dynamicForm/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"请假单\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("f1"));

        mockMvc.perform(post("/dynamicForm/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"f1\",\"name\":\"请假单\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/dynamicForm/info")
                        .param("id", "f1").param("version", "1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("请假单"));

        mockMvc.perform(get("/dynamicForm/info")
                        .param("id", "f1").param("version", "1").param("resolveDefault", "true")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("请假单-动态默认"));

        mockMvc.perform(get("/dynamicForm/fieldTypes")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].customType").value("ORG_SELECTOR"));

        mockMvc.perform(post("/dynamicForm/custom/action")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customType\":\"ORG_SELECTOR\",\"action\":\"ping\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true));

        mockMvc.perform(post("/dynamicForm/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/dynamicForm/deploy")
                        .param("formId", "f1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("1"));

        mockMvc.perform(post("/dynamicForm/stop")
                        .param("formId", "f1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(dynamicFormService).stop("f1");

        mockMvc.perform(post("/dynamicForm/remove")
                        .param("id", "f1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(dynamicFormService).delete("f1");

        mockMvc.perform(post("/dynamicForm/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"formId\":\"f1\",\"data\":{\"title\":\"测试\"}}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("inst-1"));

        mockMvc.perform(get("/dynamicForm/publishedForms")
                        .param("formId", "f1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].latestVersion").value("1"));

        mockMvc.perform(post("/dynamicForm/instance/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].id").value("inst-1"));

        mockMvc.perform(get("/dynamicForm/instance/info")
                        .param("formInstanceId", "inst-1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.formInstanceId").value("inst-1"));
    }

    @Test
    @DisplayName("POST /dynamicForm/submit 发生 FormValidationException 应返回 HTTP 400 与结构化 data.fieldErrors")
    void submitShouldReturnStructuredFieldErrorsOnValidationFailure() throws Exception {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        fieldErrors.put("start_date", "开始日期格式不正确，应为 yyyy-MM-dd");
        fieldErrors.put("amount", "金额 必须为数字");
        when(dynamicFormService.submit(any())).thenThrow(new FormValidationException(fieldErrors));

        mockMvc.perform(post("/dynamicForm/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"formId\":\"f1\",\"data\":{\"start_date\":\"2026-02-30\",\"amount\":\"NaN\"}}")
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("开始日期格式不正确，应为 yyyy-MM-dd（共 2 处校验未通过）"))
                .andExpect(jsonPath("$.data.fieldErrors.start_date").value("开始日期格式不正确，应为 yyyy-MM-dd"))
                .andExpect(jsonPath("$.data.fieldErrors.amount").value("金额 必须为数字"));
    }

}
