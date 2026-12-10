package com.cat.simple.ai.controller;

import com.cat.common.model.page.PageResult;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.AiProviderVO;
import com.cat.simple.ai.model.vo.AiRemoteModelVO;
import com.cat.simple.ai.model.vo.AiSystemPromptVO;
import com.cat.simple.ai.service.AiChannelService;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.service.AiProviderService;
import com.cat.simple.ai.service.AiSystemPromptService;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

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
 * AI 阶段一全部 4 个配置控制器 L1 Web 切片测试
 */
@CatWebMvcTest(controllers = {
        AiProviderController.class,
        AiChannelController.class,
        AiModelController.class,
        AiSystemPromptController.class
})
@DisplayName("AI 配置控制器 Web 切片测试")
class AiConfigControllersWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AiProviderService aiProviderService;
    @MockitoBean
    private AiChannelService aiChannelService;
    @MockitoBean
    private AiModelService aiModelService;
    @MockitoBean
    private AiSystemPromptService aiSystemPromptService;

    @Test
    @DisplayName("未登录访问 AI 配置接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/ai/model/defaultModelSettings"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(aiModelService);
    }

    @Test
    @DisplayName("供应商与系统提示词接口应正确校验入参并路由")
    void providerAndSystemPromptEndpointsShouldRouteCorrectly() throws Exception {
        AiProviderVO providerVO = new AiProviderVO();
        providerVO.setId(1);
        providerVO.setName("OpenAI");
        when(aiProviderService.add(any())).thenReturn(1);
        when(aiProviderService.info(1)).thenReturn(providerVO);
        when(aiProviderService.queryPage(any())).thenReturn(PageResult.of(List.of(providerVO), 1L, 1L, 10L));

        mockMvc.perform(post("/ai/provider/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/ai/provider/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "OpenAI", "baseUrl": "https://api.openai.com/v1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));

        mockMvc.perform(post("/ai/provider/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": 1, "name": "OpenAI", "baseUrl": "https://api.openai.com/v1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(aiProviderService).update(any());

        mockMvc.perform(get("/ai/provider/info").param("id", "1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("OpenAI"));

        mockMvc.perform(post("/ai/provider/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(post("/ai/provider/remove").param("id", "1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(aiProviderService).delete(1);

        // SystemPrompt
        AiSystemPromptVO promptVO = new AiSystemPromptVO();
        promptVO.setId(2);
        promptVO.setPrompt("hello");
        when(aiSystemPromptService.add(any())).thenReturn(2);
        when(aiSystemPromptService.info(2)).thenReturn(promptVO);
        when(aiSystemPromptService.queryPage(any())).thenReturn(PageResult.of(List.of(promptVO), 1L, 1L, 10L));

        mockMvc.perform(post("/ai/systemPrompt/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description": "默认", "prompt": "hello"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(2));

        mockMvc.perform(post("/ai/systemPrompt/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": 2, "description": "新", "prompt": "hi"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/ai/systemPrompt/info").param("id", "2").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.prompt").value("hello"));

        mockMvc.perform(post("/ai/systemPrompt/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(post("/ai/systemPrompt/delete").param("id", "2").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        verify(aiSystemPromptService).delete(2);
    }

    @Test
    @DisplayName("渠道与模型全部接口应正确路由与校验")
    void channelAndModelEndpointsShouldRouteCorrectly() throws Exception {
        AiChannelVO channelVO = new AiChannelVO();
        channelVO.setId(3);
        channelVO.setName("主渠道");
        when(aiChannelService.add(any())).thenReturn(3);
        when(aiChannelService.info(3)).thenReturn(channelVO);
        when(aiChannelService.queryPage(any())).thenReturn(PageResult.of(List.of(channelVO), 1L, 1L, 10L));
        when(aiChannelService.test(any())).thenReturn(true);
        when(aiChannelService.fetchRemoteModels(any())).thenReturn(List.of(new AiRemoteModelVO().setModel("gpt-4o")));
        when(aiChannelService.listByType(ModelType.CHAT)).thenReturn(List.of(channelVO));

        mockMvc.perform(post("/ai/channel/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "主渠道", "baseUrl": "https://api.example.com/v1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(3));

        mockMvc.perform(post("/ai/channel/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": 3, "name": "主渠道"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/ai/channel/info").param("id", "3").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/ai/channel/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/ai/channel/test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"baseUrl": "https://api.example.com/v1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(post("/ai/channel/models")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"baseUrl": "https://api.example.com/v1"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].model").value("gpt-4o"));
        mockMvc.perform(get("/ai/channel/listByType").param("type", "CHAT").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ai/channel/listByType").param("type", "BAD").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(-1));
        mockMvc.perform(post("/ai/channel/remove").param("id", "3").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());

        // Model endpoints
        AiModelVO modelVO = new AiModelVO();
        modelVO.setId("m-1");
        modelVO.setName("BGE");
        when(aiModelService.add(any())).thenReturn("m-1");
        when(aiModelService.info("m-1")).thenReturn(modelVO);
        when(aiModelService.queryPage(any())).thenReturn(PageResult.of(List.of(modelVO), 1L, 1L, 10L));
        when(aiModelService.defaultModelSettings()).thenReturn(Map.of("EMBEDDING", modelVO));

        mockMvc.perform(post("/ai/model/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "BGE", "model": "bge-m3", "type": "EMBEDDING"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("m-1"));
        mockMvc.perform(post("/ai/model/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": "m-1", "name": "BGE", "model": "bge-m3", "type": "EMBEDDING"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ai/model/info").param("id", "m-1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/ai/model/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ai/model/defaultModelSettings").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.EMBEDDING.id").value("m-1"));
        mockMvc.perform(post("/ai/model/setDefaultModel")
                        .param("type", "EMBEDDING")
                        .param("modelId", "m-1")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/ai/model/clearDefaultModel")
                        .param("type", "EMBEDDING")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/ai/model/remove").param("id", "m-1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk());
    }

}
