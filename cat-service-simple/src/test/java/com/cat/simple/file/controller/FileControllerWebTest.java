package com.cat.simple.file.controller;

import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.file.service.FileService;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * FileController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = FileController.class)
@DisplayName("FileController Web 切片测试")
class FileControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FileService fileService;

    @Test
    @DisplayName("未登录访问文件接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/file/list"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(fileService);
    }

    @Test
    @DisplayName("云盘与动态表单上传/下载/目录管理全部接口应校验入参、委派 Service 且 size 为数字")
    void allFileEndpointsShouldRouteAndSerializeSizeAsNumber() throws Exception {
        FileInfoVO fileVo = new FileInfoVO();
        fileVo.setId("file-001");
        fileVo.setFilename("demo.txt");
        fileVo.setSize(1024L);

        when(fileService.upload(any(), eq("0"))).thenReturn(fileVo);
        when(fileService.createFolder("文档", "0")).thenReturn(fileVo);
        when(fileService.list("0")).thenReturn(List.of(fileVo));
        when(fileService.uploadDynamicForm(any())).thenReturn(fileVo);

        MockMultipartFile uploadFile = new MockMultipartFile(
                "uploadFile", "demo.txt", MediaType.TEXT_PLAIN_VALUE, "hello".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/file/upload").file(uploadFile).with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("file-001"))
                .andExpect(jsonPath("$.data.size").isNumber())
                .andExpect(jsonPath("$.data.size").value(1024));

        mockMvc.perform(post("/file/createFolder").param("fileName", "   ").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/file/createFolder").param("fileName", "文档").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/file/list").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].filename").value("demo.txt"));

        mockMvc.perform(get("/file/download").param("fileId", "file-001").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());
        verify(fileService).download(eq("file-001"), any(), any());

        mockMvc.perform(post("/file/rename")
                        .param("fileId", "file-001")
                        .param("filename", "new.txt")
                        .with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());
        verify(fileService).rename("file-001", "new.txt");

        mockMvc.perform(post("/file/delete").param("fileId", "file-001").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());
        verify(fileService).delete("file-001");

        mockMvc.perform(multipart("/file/uploadDynamicForm").file(uploadFile).with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/file/downloadDynamicForm").param("fileId", "file-001").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk());
        verify(fileService).downloadDynamicForm(eq("file-001"), any(), any());
    }

}
