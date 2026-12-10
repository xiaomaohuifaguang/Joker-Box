package com.cat.simple.ai.controller;

import com.cat.common.model.response.HttpResult;
import com.cat.simple.ai.enums.ChatRole;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.service.AiChannelService;
import com.cat.simple.ai.service.AiChatService;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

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
 * AI 对话控制器 L1 Web 切片测试
 */
@CatWebMvcTest(controllers = AiController.class)
@DisplayName("AiController 对话接口 Web 切片测试")
class AiControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AiChatService aiChatService;
    @MockitoBean
    private AiChannelService aiChannelService;

    @Test
    @DisplayName("未登录访问对话与会话接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/ai/completions/sessions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(aiChatService);
    }

    @Test
    @DisplayName("对话、会话查询、模型列表与附件上传下载接口应正确校验并路由")
    void chatEndpointsShouldRouteAndValidateCorrectly() throws Exception {
        // 空内容触发 @Valid 400
        mockMvc.perform(post("/ai/completions/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest());

        // 同步对话
        ChatMessageVO ans = new ChatMessageVO()
                .setSessionId("s-1")
                .setMessageId("m-1")
                .setRole(ChatRole.ASSISTANT.name())
                .setContent("你好！");
        when(aiChatService.chat(any())).thenReturn(HttpResult.back(ans));
        mockMvc.perform(post("/ai/completions/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"你好\",\"stream\":false}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value("你好！"))
                .andExpect(jsonPath("$.data.role").value("ASSISTANT"));

        // 流式对话返回 SseEmitter
        SseEmitter emitter = new SseEmitter(5_000L);
        emitter.complete();
        when(aiChatService.chat(any())).thenReturn(emitter);
        mockMvc.perform(post("/ai/completions/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"流式测试\",\"stream\":true}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        // 会话列表
        when(aiChatService.sessions()).thenReturn(List.of(new ChatSessionVO().setSessionId("s-1").setTitle("会话1")));
        mockMvc.perform(get("/ai/completions/sessions").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].title").value("会话1"));

        // 会话消息列表
        when(aiChatService.messages("s-1")).thenReturn(List.of(ans));
        mockMvc.perform(get("/ai/completions/messages")
                        .param("sessionId", "s-1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].messageId").value("m-1"));

        // 模型列表与渠道分组列表
        AiModelVO modelVO = new AiModelVO();
        modelVO.setId("mod-1");
        when(aiChatService.chatModels()).thenReturn(List.of(modelVO));
        mockMvc.perform(get("/ai/completions/models").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("mod-1"));

        AiChannelVO channelVO = new AiChannelVO();
        channelVO.setId(5);
        channelVO.setName("OpenAI");
        when(aiChannelService.listByType(ModelType.CHAT)).thenReturn(List.of(channelVO));
        mockMvc.perform(get("/ai/completions/channelsWithModels").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("OpenAI"));

        // 附件上传与下载
        FileInfoVO fileVO = new FileInfoVO();
        fileVO.setId("file-1");
        fileVO.setFilename("note.pdf");
        when(aiChatService.fileUpload(any())).thenReturn(fileVO);
        MockMultipartFile file = new MockMultipartFile("uploadFile", "note.pdf", "application/pdf", new byte[]{1, 2});
        mockMvc.perform(multipart("/ai/completions/fileUpload")
                        .file(file)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("file-1"));

        mockMvc.perform(get("/ai/completions/fileDownload")
                        .param("fileId", "file-1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(aiChatService).fileDownload(eq("file-1"), any(), any());
    }

}
