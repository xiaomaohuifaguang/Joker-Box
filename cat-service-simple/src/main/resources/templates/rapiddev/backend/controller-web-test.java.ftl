package ${domainFullPackage}.controller;

import com.cat.common.model.page.PageResult;
import ${domainFullPackage}.model.vo.${entityName}VO;
import ${domainFullPackage}.service.${entityName}Service;
import ${basePackage}.support.CatWebMvcTest;
import ${basePackage}.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

@CatWebMvcTest(controllers = ${entityName}Controller.class)
@DisplayName("${entityName}Controller Web 切片测试")
class ${entityName}ControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ${entityName}Service ${entityVarName}Service;

    @Test
    @DisplayName("未登录访问${tableComment}接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("${routePath}/info").param("${primaryKey.fieldName}", "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(${entityVarName}Service);
    }

    @Test
    @DisplayName("详情、分页与删除接口应正确路由")
    void endpointsShouldRouteCorrectly() throws Exception {
<#assign sampleId = "1">
<#assign sampleParam = "1">
<#if primaryKey.javaType == "Long"><#assign sampleId = "1L"><#elseif primaryKey.javaType == "String"><#assign sampleId = '"id-1"'><#assign sampleParam = "id-1"></#if>
        ${entityName}VO vo = new ${entityName}VO().set${primaryKey.fieldNameCap}(${sampleId});
        when(${entityVarName}Service.info(${sampleId})).thenReturn(vo);
        when(${entityVarName}Service.queryPage(any())).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));

        mockMvc.perform(get("${routePath}/info")
                        .param("${primaryKey.fieldName}", "${sampleParam}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        mockMvc.perform(post("${routePath}/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(post("${routePath}/remove")
                        .param("${primaryKey.fieldName}", "${sampleParam}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(${entityVarName}Service).delete(${sampleId});
    }

}
