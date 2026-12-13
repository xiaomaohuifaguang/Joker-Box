package com.cat.simple.rapiddev.controller;

import com.cat.simple.rapiddev.model.dto.CodeGenRequestDTO;
import com.cat.simple.rapiddev.model.vo.CodeGenPreviewVO;
import com.cat.simple.rapiddev.model.vo.GeneratedTreeNodeVO;
import com.cat.simple.rapiddev.model.vo.TableSummaryVO;
import com.cat.simple.rapiddev.service.RapidDevelopmentService;
import com.cat.simple.rapiddev.service.impl.RapidDevelopmentServiceImpl;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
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
 * RapidDevelopmentController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = RapidDevelopmentController.class)
@DisplayName("RapidDevelopmentController Web 切片测试")
class RapidDevelopmentControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RapidDevelopmentService rapidDevelopmentService;

    @Test
    @DisplayName("未登录访问代码生成接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/rapidDevelopment/tables"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(rapidDevelopmentService);
    }

    @Test
    @DisplayName("非法表名或含 SQL 注入字符的生成请求应被 @Pattern 拦截返回 400")
    void shouldRejectInvalidTableNameWith400() throws Exception {
        mockMvc.perform(post("/rapidDevelopment/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tableName": "cat_user; DROP TABLE cat_user"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/rapidDevelopment/downloadZip")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tableName": ""}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        verifyNoInteractions(rapidDevelopmentService);
    }

    @Test
    @DisplayName("选表、树形生成预览与下载 ZIP 接口应正确路由至服务层")
    void allEndpointsShouldRouteCorrectly() throws Exception {
        when(rapidDevelopmentService.listTables("cat_")).thenReturn(List.of(
                new TableSummaryVO("cat_user", "用户表", LocalDateTime.of(2026, 12, 10, 8, 0))
        ));
        GeneratedTreeNodeVO leaf = new GeneratedTreeNodeVO()
                .setName("UserDO.java")
                .setPath("cat-service-simple/src/main/java/com/cat/simple/user/model/entity/UserDO.java")
                .setType(RapidDevelopmentServiceImpl.NODE_TYPE_FILE)
                .setLanguage("java")
                .setContent("public class UserDO {}");
        GeneratedTreeNodeVO dir = new GeneratedTreeNodeVO()
                .setName("cat-service-simple/src/main/java/com/cat/simple/user/model/entity")
                .setPath("cat-service-simple/src/main/java/com/cat/simple/user/model/entity")
                .setType(RapidDevelopmentServiceImpl.NODE_TYPE_DIR)
                .setChildren(List.of(leaf));
        CodeGenPreviewVO preview = new CodeGenPreviewVO()
                .setTableName("cat_user")
                .setTableComment("用户表")
                .setDomainPackage("user")
                .setEntityName("User")
                .setReadme("# Guide")
                .setFileCount(1)
                .setBackendTree(List.of(dir))
                .setFrontendTree(List.of());
        when(rapidDevelopmentService.generate(any(CodeGenRequestDTO.class))).thenReturn(preview);

        mockMvc.perform(get("/rapidDevelopment/tables")
                        .param("search", "cat_")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].tableName").value("cat_user"));

        mockMvc.perform(post("/rapidDevelopment/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tableName": "cat_user", "includeTests": true}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.entityName").value("User"))
                .andExpect(jsonPath("$.data.fileCount").value(1))
                .andExpect(jsonPath("$.data.backendTree[0].type").value("dir"))
                .andExpect(jsonPath("$.data.backendTree[0].children[0].name").value("UserDO.java"))
                .andExpect(jsonPath("$.data.backendTree[0].children[0].type").value("file"))
                .andExpect(jsonPath("$.data.frontendTree").isArray())
                .andExpect(jsonPath("$.data.frontendTree").isEmpty());

        mockMvc.perform(post("/rapidDevelopment/downloadZip")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tableName": "cat_user"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(rapidDevelopmentService).downloadZip(any(CodeGenRequestDTO.class), any());
    }

}
