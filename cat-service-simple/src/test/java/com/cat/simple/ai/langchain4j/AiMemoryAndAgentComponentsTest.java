package com.cat.simple.ai.langchain4j;

import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.rocketmq.RocketMqService;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.langchain4j.guardrails.SystemInputGuardrail;
import com.cat.simple.ai.langchain4j.guardrails.SystemOutputGuardrail;
import com.cat.simple.ai.langchain4j.service.AiServicesBuilder;
import com.cat.simple.ai.langchain4j.service.CatAiService;
import com.cat.simple.ai.langchain4j.skill.CatSkills;
import com.cat.simple.ai.langchain4j.skill.SkillsBuilder;
import com.cat.simple.ai.langchain4j.store.DbMemoryStore;
import com.cat.simple.ai.langchain4j.store.RedisMemoryStore;
import com.cat.simple.ai.langchain4j.tool.SecurityContextToolExecutor;
import com.cat.simple.ai.langchain4j.vector.VectorService;
import com.cat.simple.ai.mapper.AiMemoryMapper;
import com.cat.simple.ai.mapper.handler.ChatAttachmentListTypeHandler;
import com.cat.simple.ai.model.entity.AiMemoryDO;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.model.entity.QaVectorMessage;
import com.cat.simple.ai.model.vo.AiToolUserInfoVO;
import com.cat.simple.ai.mq.QaVectorConsumer;
import com.cat.simple.ai.mq.QaVectorProducer;
import com.cat.simple.ai.opensearch.QaIndexConfig;
import com.cat.simple.ai.remote.MinerUClient;
import com.cat.simple.ai.tools.file.FileParseTools;
import com.cat.simple.ai.tools.system.CommandTools;
import com.cat.simple.ai.tools.system.SystemTools;
import com.cat.simple.ai.tools.weather.WeatherRequest;
import com.cat.simple.ai.tools.weather.WeatherTools;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.file.service.FileService;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.model.vo.UserExtendVO;
import com.cat.simple.system.model.vo.UserVO;
import com.cat.simple.system.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.service.tool.AiServiceTool;
import dev.langchain4j.service.tool.ToolExecutionResult;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import dev.langchain4j.skills.Skill;
import org.apache.rocketmq.common.message.MessageExt;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AI 记忆存储、工具、守卫、技能与 QA 管道单元测试")
class AiMemoryAndAgentComponentsTest {

    @Mock
    private AiMemoryMapper aiMemoryMapper;
    @Mock
    private CacheService cacheService;
    @Mock
    private UserService userService;
    @Mock
    private FileService fileService;
    @Mock
    private MinerUClient minerUClient;
    @Mock
    private OpenSearchService openSearchService;
    @Mock
    private VectorService vectorService;
    @Mock
    private RocketMqService rocketMqService;

    @Test
    @DisplayName("DbMemoryStore 应支持消息读写、更新、删除与空 memoryId 防护")
    void dbMemoryStoreShouldPersistAndRestoreMessages() {
        DbMemoryStore store = new DbMemoryStore(aiMemoryMapper);
        assertThat(store.getMessages(null)).isEmpty();
        store.updateMessages(null, List.of());
        store.deleteMessages(null);
        verify(aiMemoryMapper, never()).selectOne(any());

        when(aiMemoryMapper.selectOne(any())).thenReturn(null);
        assertThat(store.getMessages("s-1")).isEmpty();

        List<ChatMessage> msgs = List.of(UserMessage.from("你好"), AiMessage.from("世界"));
        store.updateMessages("s-1", msgs);
        ArgumentCaptor<AiMemoryDO> insertCaptor = ArgumentCaptor.forClass(AiMemoryDO.class);
        verify(aiMemoryMapper).insert(insertCaptor.capture());
        String savedJson = insertCaptor.getValue().getMessages();

        AiMemoryDO existing = new AiMemoryDO().setId(1L).setSessionId("s-1").setMessages(savedJson);
        when(aiMemoryMapper.selectOne(any())).thenReturn(existing);
        List<ChatMessage> restored = store.getMessages("s-1");
        assertThat(restored).hasSize(2);

        store.updateMessages("s-1", List.of(UserMessage.from("新消息")));
        verify(aiMemoryMapper).updateById(existing);

        store.deleteMessages("s-1");
        verify(aiMemoryMapper).delete(any());
    }

    @Test
    @DisplayName("RedisMemoryStore 应统一通过带 30 分钟 TTL 的 CacheKey 读写删除")
    void redisMemoryStoreShouldUseBoundedCacheKey() {
        RedisMemoryStore store = new RedisMemoryStore(cacheService);
        assertThat(store.getMessages(null)).isEmpty();

        store.updateMessages("s-2", List.of(UserMessage.from("hi")));
        ArgumentCaptor<Object> jsonCaptor = ArgumentCaptor.forClass(Object.class);
        verify(cacheService).set(eq(AiConstants.CHAT_MEMORY), jsonCaptor.capture(), eq("s-2"));

        when(cacheService.get(AiConstants.CHAT_MEMORY, String.class, "s-2"))
                .thenReturn(String.valueOf(jsonCaptor.getValue()));
        assertThat(store.getMessages("s-2")).hasSize(1);

        store.deleteMessages("s-2");
        verify(cacheService).delete(AiConstants.CHAT_MEMORY, "s-2");
    }

    @Test
    @DisplayName("ChatAttachmentListTypeHandler 应兼容标准与历史时间格式并精确还原 FileInfoVO 列表")
    void attachmentTypeHandlerShouldRoundTripSafely() throws Exception {
        ChatAttachmentListTypeHandler handler = new ChatAttachmentListTypeHandler();
        FileInfoVO file = new FileInfoVO();
        file.setId("f-1");
        file.setFilename("doc.pdf");
        file.setContentType("application/pdf");
        file.setCreateTime(LocalDateTime.of(2026, 12, 10, 12, 30, 0));

        PreparedStatement ps = mock(PreparedStatement.class);
        handler.setNonNullParameter(ps, 1, List.of(file), null);
        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(ps).setString(eq(1), jsonCaptor.capture());

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("files")).thenReturn(jsonCaptor.getValue());
        List<FileInfoVO> parsed = handler.getNullableResult(rs, "files");
        assertThat(parsed).hasSize(1);
        assertThat(parsed.getFirst().getFilename()).isEqualTo("doc.pdf");

        when(rs.getString(1)).thenReturn("[{\"id\":\"f-2\",\"filename\":\"legacy.png\",\"createTime\":\"2026-01-01 08:00:00\",\"extraIgnored\":true}]");
        List<FileInfoVO> legacy = handler.getNullableResult(rs, 1);
        assertThat(legacy).hasSize(1);
        assertThat(legacy.getFirst().getId()).isEqualTo("f-2");

        when(rs.getString("empty")).thenReturn(" ");
        assertThat(handler.getNullableResult(rs, "empty")).isEmpty();
    }

    @Test
    @DisplayName("守卫、技能加载与 AiServicesBuilder 应可离线成功装配 CatAiService")
    void guardrailsSkillsAndAiServicesBuilderShouldAssemble() {
        SystemInputGuardrail inGuard = new SystemInputGuardrail();
        SystemOutputGuardrail outGuard = new SystemOutputGuardrail();
        assertThat(inGuard.validate(UserMessage.from("hi")).isSuccess()).isTrue();
        assertThat(outGuard.validate(AiMessage.from("hello")).isSuccess()).isTrue();

        Skill emojiSkill = new CatSkills().emojiSkill();
        assertThat(emojiSkill.name()).isEqualTo("emoji-style");

        AiProperties props = new AiProperties();
        AiServicesBuilder builder = new AiServicesBuilder(
                new DbMemoryStore(aiMemoryMapper),
                new SystemTools(userService),
                new CommandTools(props),
                new FileParseTools(minerUClient, fileService),
                new ModelBuilder(props),
                emojiSkill,
                new SkillsBuilder(),
                inGuard,
                outGuard,
                props
        );

        CatAiService service = builder.makeAiService(
                mock(ChatModel.class),
                mock(StreamingChatModel.class),
                CatAiService.class,
                "你是智能助手"
        );
        assertThat(service).isNotNull();
    }

    @Test
    @DisplayName("SystemTools、WeatherTools、CommandTools 与 FileParseTools 行为与安全拦截应正确")
    void toolsShouldEnforceSecurityAndCleanup(@TempDir Path tempDir) throws Exception {
        // SystemTools
        SystemTools systemTools = new SystemTools(userService);
        String timeStr = systemTools.getCurrentTime();
        assertThat(timeStr).contains("星期").doesNotEndWith(")");

        SecurityContextHolder.clearContext();
        assertThatThrownBy(systemTools::getUserInfo)
                .isInstanceOf(BaseBusinessException.class)
                .extracting("code").isEqualTo(401L);

        UserVO userVO = new UserVO();
        userVO.setId(7);
        userVO.setUsername("cat");
        userVO.setNickname("小猫");
        UserExtendVO extend = new UserExtendVO();
        extend.setSex("男");
        extend.setMail("cat@example.com");
        extend.setPhone(13800138000L);
        userVO.setUserExtend(extend);

        RoleVO adminRole = new RoleVO();
        adminRole.setName("管理员");
        adminRole.setAdmin("1");
        OrgVO orgVO = new OrgVO();
        orgVO.setName("研发部");

        when(userService.getUserInfo(7)).thenReturn(userVO);
        when(userService.getRolesByUserId(7)).thenReturn(List.of(adminRole));
        when(userService.getOrgsByUserId(7)).thenReturn(List.of(orgVO));

        LoginUser loginUser = new LoginUser().setUserId(7).setUsername("cat").setNickname("小猫").setAdmin(true);
        AiToolUserInfoVO info = SecurityUtils.runWithLoginUser(loginUser, systemTools::getUserInfo);
        assertThat(info.getUsername()).isEqualTo("cat");
        assertThat(info.isAdmin()).isTrue();
        assertThat(info.getRoles()).containsExactly("管理员");
        assertThat(info.getOrgs()).containsExactly("研发部");
        assertThat(info.getPhone()).isEqualTo("13800138000");

        // WeatherTools
        WeatherTools weatherTools = new WeatherTools();
        WeatherRequest weatherReq = new WeatherRequest();
        weatherReq.setCity("北京");
        assertThat(weatherTools.getWeather(weatherReq)).contains("北京");
        assertThat(weatherTools.getWeather(null)).contains("未知城市");

        // CommandTools
        AiProperties props = new AiProperties();
        props.setWorkspace(tempDir.toString());
        CommandTools commandTools = new CommandTools(props);
        assertThat(commandTools.runCommand(" ")).contains("rejected");
        assertThat(commandTools.runCommand("rm -rf /tmp")).contains("forbidden pattern");
        assertThat(commandTools.runCommand("echo a && echo b")).contains("metacharacter");
        assertThat(commandTools.runCommand("cat /etc/passwd")).contains("absolute path");
        assertThat(commandTools.runCommand("cat ../secret.txt")).contains("escapes workspace");
        assertThat(commandTools.runCommand("echo hello-workspace")).contains("hello-workspace");

        props.setCommandToolEnabled(false);
        assertThat(commandTools.runCommand("echo hello")).contains("disabled");

        // FileParseTools: 验证异常时仍清理临时文件
        Path tmpDoc = tempDir.resolve("sample.pdf");
        Files.writeString(tmpDoc, "pdf-bytes");
        when(fileService.saveLocalAgentFileById("f-doc")).thenReturn(tmpDoc.toString());
        when(minerUClient.parseToMarkdown(any(File.class))).thenReturn("# Title");
        FileParseTools fileParseTools = new FileParseTools(minerUClient, fileService);
        assertThat(fileParseTools.parseToMarkdown("f-doc")).isEqualTo("# Title");
        assertThat(Files.exists(tmpDoc)).isFalse();

        // MinerUClient 解析工具方法
        ObjectMapper om = new ObjectMapper();
        String json = "{\"results\":{\"report\":{\"md_content\":\"# 报告正文\"}}}";
        assertThat(MinerUClient.extractMarkdown(om.readTree(json), "report")).isEqualTo("# 报告正文");
        assertThat(MinerUClient.extractMarkdown(om.readTree(json), "other")).isEqualTo("# 报告正文");
        assertThat(MinerUClient.stripExtension("report.pdf")).isEqualTo("report");
    }

    @Test
    @DisplayName("SecurityContextToolExecutor 应在空白子线程透传 LoginUser 与 traceId 并在正常/异常后彻底清理")
    void securityContextToolExecutorShouldPropagateLoginUserAndTraceIdAcrossThreads() throws Exception {
        UserVO userVO = new UserVO();
        userVO.setId(7);
        userVO.setUsername("cat");
        userVO.setNickname("小猫");
        RoleVO adminRole = new RoleVO();
        adminRole.setName("管理员");
        adminRole.setAdmin("1");
        OrgVO orgVO = new OrgVO();
        orgVO.setName("研发部");
        when(userService.getUserInfo(7)).thenReturn(userVO);
        when(userService.getRolesByUserId(7)).thenReturn(List.of(adminRole));
        when(userService.getOrgsByUserId(7)).thenReturn(List.of(orgVO));

        SystemTools systemTools = new SystemTools(userService);
        AiServiceTool getUserInfoTool = SecurityContextToolExecutor.wrapBeanTools(systemTools).stream()
                .filter(t -> "getUserInfo".equals(t.name()))
                .findFirst()
                .orElseThrow();

        LoginUser loginUser = new LoginUser()
                .setUserId(7)
                .setUsername("cat")
                .setNickname("小猫")
                .setAdmin(true)
                .setRoleIds(List.of(1));
        InvocationParameters params = InvocationParameters.from(Map.of(
                AiConstants.INVOCATION_PARAM_LOGIN_USER, loginUser,
                AiConstants.INVOCATION_PARAM_TRACE_ID, "trace-tool-001"
        ));
        InvocationContext invocationContext = InvocationContext.builder()
                .chatMemoryId("s-tool-1")
                .invocationParameters(params)
                .build();
        ToolExecutionRequest request = ToolExecutionRequest.builder()
                .id("call-1")
                .name("getUserInfo")
                .arguments("{}")
                .build();

        try (ExecutorService worker = Executors.newSingleThreadExecutor()) {
            // 1. 正常执行：空白子线程可读取 LoginUser 并返回结果，结束后彻底清理
            Future<String> normalFuture = worker.submit(() -> {
                assertThat(SecurityUtils.getLoginUserOrNull()).isNull();
                assertThat(MDC.get(TraceIdFilter.MDC_KEY)).isNull();
                ToolExecutionResult result = getUserInfoTool.toolExecutor().executeWithContext(request, invocationContext);
                assertThat(SecurityUtils.getLoginUserOrNull()).isNull();
                assertThat(MDC.get(TraceIdFilter.MDC_KEY)).isNull();
                return result.resultText();
            });
            assertThat(normalFuture.get()).contains("cat", "小猫", "管理员", "研发部");

            // 2. 抛异常执行：安全上下文与 MDC 依然必须彻底清理
            ToolExecutor failingExecutor = SecurityContextToolExecutor.wrap(new ToolExecutor() {
                @Override
                public String execute(ToolExecutionRequest req, Object memoryId) {
                    throw new IllegalStateException("tool boom");
                }

                @Override
                public ToolExecutionResult executeWithContext(ToolExecutionRequest req, InvocationContext ctx) {
                    assertThat(SecurityUtils.getUserId()).isEqualTo(7);
                    assertThat(MDC.get(TraceIdFilter.MDC_KEY)).isEqualTo("trace-tool-001");
                    throw new IllegalStateException("tool boom");
                }
            });
            Future<Boolean> failureCleanupFuture = worker.submit(() -> {
                assertThatThrownBy(() -> failingExecutor.executeWithContext(request, invocationContext))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("tool boom");
                return SecurityUtils.getLoginUserOrNull() == null && MDC.get(TraceIdFilter.MDC_KEY) == null;
            });
            assertThat(failureCleanupFuture.get()).isTrue();

            // 3. wrapToolProvider 保留 isDynamic 并包装动态返回的工具执行器
            AtomicReference<String> observedTraceId = new AtomicReference<>();
            AtomicReference<Integer> observedUserId = new AtomicReference<>();
            ToolSpecification dynamicSpec = ToolSpecification.builder().name("dynamicPing").description("ping").build();
            ToolProvider dynamicProvider = new ToolProvider() {
                @Override
                public ToolProviderResult provideTools(ToolProviderRequest req) {
                    return ToolProviderResult.builder()
                            .add(dynamicSpec, (r, m) -> {
                                observedUserId.set(SecurityUtils.getUserId());
                                observedTraceId.set(MDC.get(TraceIdFilter.MDC_KEY));
                                return "pong";
                            })
                            .build();
                }

                @Override
                public boolean isDynamic() {
                    return true;
                }
            };
            ToolProvider wrappedProvider = SecurityContextToolExecutor.wrapToolProvider(dynamicProvider);
            assertThat(wrappedProvider.isDynamic()).isTrue();
            ToolProviderResult provided = wrappedProvider.provideTools(
                    ToolProviderRequest.builder().invocationContext(invocationContext).userMessage(UserMessage.from("hi")).build());
            assertThat(provided.toolExecutorByName("dynamicPing"))
                    .isInstanceOf(SecurityContextToolExecutor.class);
            ToolExecutionResult dynamicResult = worker.submit(() ->
                    provided.toolExecutorByName("dynamicPing").executeWithContext(
                            ToolExecutionRequest.builder().id("call-2").name("dynamicPing").arguments("{}").build(),
                            invocationContext)).get();
            assertThat(dynamicResult.resultText()).isEqualTo("pong");
            assertThat(observedUserId.get()).isEqualTo(7);
            assertThat(observedTraceId.get()).isEqualTo("trace-tool-001");

            // 4. 未传 loginUser 时必须隔离为空上下文，防止误继承线程池残留身份，结束后恢复外层现场
            AtomicReference<LoginUser> observedInsideEmpty = new AtomicReference<>(loginUser);
            ToolExecutor isolationExecutor = SecurityContextToolExecutor.wrap((r, m) -> {
                observedInsideEmpty.set(SecurityUtils.getLoginUserOrNull());
                return "ok";
            });
            InvocationContext emptyCtx = InvocationContext.builder()
                    .chatMemoryId("s-tool-empty")
                    .invocationParameters(InvocationParameters.from(Map.of()))
                    .build();
            LoginUser staleUser = new LoginUser().setUserId(999).setUsername("stale");
            Integer restoredOuterId = worker.submit(() -> {
                SecurityContextHolder.setContext(SecurityUtils.createSecurityContext(staleUser));
                try {
                    isolationExecutor.executeWithContext(request, emptyCtx);
                    return SecurityUtils.getUserIdOrNull();
                } finally {
                    SecurityContextHolder.clearContext();
                }
            }).get();
            assertThat(observedInsideEmpty.get()).isNull();
            assertThat(restoredOuterId).isEqualTo(999);
        }
        assertThat(SecurityContextToolExecutor.wrapBeanTools(null)).isEmpty();
        assertThat(SecurityContextToolExecutor.wrapToolProvider(null)).isNull();
    }

    @Test
    @DisplayName("QaIndexConfig、QaVectorProducer 与 QaVectorConsumer 应正确构建索引并完成向量化入库")
    void qaOpenSearchAndRocketMqPipelineShouldWork() throws Exception {
        // IndexConfig
        when(openSearchService.makeIndexName(AiConstants.QA_INDEX)).thenReturn("joker-box_dev_qa");
        QaIndexConfig indexConfig = new QaIndexConfig(openSearchService);
        CreateIndexRequest req = indexConfig.createIndexRequest();
        assertThat(req.index()).isEqualTo("joker-box_dev_qa");
        assertThat(req.settings().knn()).isTrue();
        assertThat(req.mappings().properties()).containsKeys("questionEmbeddings", "answerEmbeddings", "question", "answer");

        // Producer（有 RocketMqService vs 未启用）
        @SuppressWarnings("unchecked")
        ObjectProvider<RocketMqService> mqProvider = mock(ObjectProvider.class);
        AiProperties props = new AiProperties();
        QaVectorProducer producer = new QaVectorProducer(mqProvider, props);
        QaVectorMessage qa = new QaVectorMessage()
                .setId("qa-1")
                .setSessionId("s-1")
                .setQuestionMessageId("q-1")
                .setQuestion("什么是 OpenSearch")
                .setAnswerMessageId("a-1")
                .setAnswer("分布式搜索引擎");

        when(mqProvider.getIfAvailable()).thenReturn(null);
        producer.send(qa);
        verify(rocketMqService, never()).syncSend(any(), any(), any());

        when(mqProvider.getIfAvailable()).thenReturn(rocketMqService);
        producer.send(qa);
        verify(rocketMqService).syncSend("topic_qa_vector", qa, "qa-1");

        // Consumer
        @SuppressWarnings("unchecked")
        ObjectProvider<OpenSearchService> osProvider = mock(ObjectProvider.class);
        when(osProvider.getIfAvailable()).thenReturn(openSearchService);
        when(vectorService.vector("什么是 OpenSearch")).thenReturn(List.of(0.1f, 0.2f));
        when(vectorService.vector("分布式搜索引擎")).thenReturn(List.of(0.3f, 0.4f));
        when(openSearchService.index(eq(AiConstants.QA_INDEX), eq("qa-1"), any(QaVectorMessage.class))).thenReturn(true);

        QaVectorConsumer consumer = new QaVectorConsumer(osProvider, vectorService);
        MessageExt rawMsg = new MessageExt();
        rawMsg.setTopic("joker-box_dev_topic_qa_vector");
        rawMsg.setMsgId("msg-001");
        rawMsg.setBody(new ObjectMapper().writeValueAsString(qa).getBytes(StandardCharsets.UTF_8));
        consumer.onMessage(rawMsg);

        ArgumentCaptor<QaVectorMessage> indexedCaptor = ArgumentCaptor.forClass(QaVectorMessage.class);
        verify(openSearchService).index(eq(AiConstants.QA_INDEX), eq("qa-1"), indexedCaptor.capture());
        assertThat(indexedCaptor.getValue().getQuestionEmbeddings()).containsExactly(0.1f, 0.2f);
        assertThat(indexedCaptor.getValue().getAnswerEmbeddings()).containsExactly(0.3f, 0.4f);
    }

    @Test
    @DisplayName("ModelBuilder 应应用可配置上游超时（最低 10 秒保底）并正常构建同步与流式模型")
    void modelBuilderShouldApplyConfiguredTimeoutAndBuildModels() {
        AiProperties props = new AiProperties();
        ModelBuilder builder = new ModelBuilder(props);
        assertThat(builder.resolveModelTimeout()).isEqualTo(Duration.ofMillis(600_000L));

        props.setModelTimeoutMs(2_000L);
        assertThat(builder.resolveModelTimeout()).isEqualTo(Duration.ofMillis(10_000L));

        props.setModelTimeoutMs(300_000L);
        assertThat(builder.resolveModelTimeout()).isEqualTo(Duration.ofMillis(300_000L));

        AiResolvedModel resolved = new AiResolvedModel()
                .setBaseUrl("https://api.example.com/v1")
                .setApiKey("sk-test")
                .setModel("gpt-4o");
        assertThat(builder.makeChatModel(resolved)).isNotNull();
        assertThat(builder.makeStreamingChatModel(resolved)).isNotNull();
    }

}
