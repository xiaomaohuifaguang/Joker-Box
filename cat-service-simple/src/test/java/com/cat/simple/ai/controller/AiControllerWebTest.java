package com.cat.simple.ai.controller;

import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.ai.enums.ChatRole;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.model.dto.ChatMessageCursorQueryDTO;
import com.cat.simple.ai.model.dto.ChatMessageQueryDTO;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatActiveRunVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.model.vo.ChatStopVO;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
        mockMvc.perform(post("/ai/completions/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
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

        // 流式对话返回 SseEmitter 并回写防缓冲响应头
        SseEmitter emitter = new SseEmitter(5_000L);
        emitter.complete();
        when(aiChatService.chat(any())).thenReturn(emitter);
        mockMvc.perform(post("/ai/completions/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"流式测试\",\"stream\":true}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache, no-transform"))
                .andExpect(header().string("X-Accel-Buffering", "no"));

        // 断线/刷新续接流（静态路由 + 防缓冲响应头 + 参数校验）
        mockMvc.perform(post("/ai/completions/chat/resume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest());

        SseEmitter resumeEmitter = new SseEmitter(5_000L);
        resumeEmitter.complete();
        when(aiChatService.resumeChat(any())).thenReturn(resumeEmitter);
        mockMvc.perform(post("/ai/completions/chat/resume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"s-1\",\"runId\":\"r-1\",\"lastEventId\":\"100-0\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache, no-transform"))
                .andExpect(header().string("X-Accel-Buffering", "no"));

        // 主动停止流式生成
        ChatStopVO stopVO = new ChatStopVO()
                .setStopped(true).setSessionDeleted(true).setSessionId("s-1").setMessageId("m-1").setParentMessageId("u-1");
        when(aiChatService.stopChat(any())).thenReturn(stopVO);
        mockMvc.perform(post("/ai/completions/chat/stop")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"s-1\",\"runId\":\"r-1\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stopped").value(true))
                .andExpect(jsonPath("$.data.sessionDeleted").value(true))
                .andExpect(jsonPath("$.data.parentMessageId").value("u-1"));

        // 末尾失败消息重试（流式）
        SseEmitter retryEmitter = new SseEmitter(5_000L);
        retryEmitter.complete();
        when(aiChatService.retryChat(any())).thenReturn(retryEmitter);
        mockMvc.perform(post("/ai/completions/chat/retry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"s-1\",\"messageId\":\"m-1\",\"modelId\":\"mod-2\",\"stream\":true}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache, no-transform"))
                .andExpect(header().string("X-Accel-Buffering", "no"));

        // 活跃生成任务列表
        ChatActiveRunVO activeRun = new ChatActiveRunVO()
                .setSessionId("s-1").setRunId("r-1").setMessageId("m-1").setTitle("会话1").setStage("WAITING_MODEL");
        when(aiChatService.activeRuns()).thenReturn(List.of(activeRun));
        mockMvc.perform(get("/ai/completions/chat/activeRuns").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].sessionId").value("s-1"))
                .andExpect(jsonPath("$.data[0].stage").value("WAITING_MODEL"));

        // 会话标准分页与游标分页
        ChatSessionVO sessionVO = new ChatSessionVO().setSessionId("s-1").setTitle("会话1");
        when(aiChatService.sessions(any())).thenReturn(PageResult.of(List.of(sessionVO), 1, 1, 10));
        mockMvc.perform(post("/ai/completions/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current\":1,\"size\":10,\"search\":\"会话\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].title").value("会话1"));

        when(aiChatService.sessionsCursorPage(any())).thenReturn(CursorResult.of(List.of(sessionVO), true, "cur-s1", 20));
        mockMvc.perform(post("/ai/completions/sessions/cursorPage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"size\":20,\"search\":\"会话\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].title").value("会话1"))
                .andExpect(jsonPath("$.data.hasMore").value(true))
                .andExpect(jsonPath("$.data.nextCursor").value("cur-s1"));

        // 会话消息标准分页：空 sessionId 触发 @Valid 400
        mockMvc.perform(post("/ai/completions/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest());

        when(aiChatService.messages(any(ChatMessageQueryDTO.class)))
                .thenReturn(PageResult.of(List.of(ans), 1L, 1L, 10L));
        mockMvc.perform(post("/ai/completions/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"s-1\",\"current\":1,\"size\":10}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].messageId").value("m-1"));

        // 会话消息游标分页：空 sessionId 触发 @Valid 400，合法参数返回 CursorResult
        mockMvc.perform(post("/ai/completions/messages/cursorPage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"\"}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest());

        when(aiChatService.messagesCursorPage(any(ChatMessageCursorQueryDTO.class)))
                .thenReturn(CursorResult.of(List.of(ans), true, "cur-m100", 20));
        mockMvc.perform(post("/ai/completions/messages/cursorPage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"s-1\",\"cursor\":\"cur-m120\",\"size\":20}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].messageId").value("m-1"))
                .andExpect(jsonPath("$.data.hasMore").value(true))
                .andExpect(jsonPath("$.data.nextCursor").value("cur-m100"))
                .andExpect(jsonPath("$.data.size").value(20));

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
