package com.cat.simple.ai.langchain4j.service;

import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.langchain4j.ModelBuilder;
import com.cat.simple.ai.langchain4j.guardrails.SystemInputGuardrail;
import com.cat.simple.ai.langchain4j.guardrails.SystemOutputGuardrail;
import com.cat.simple.ai.langchain4j.skill.SkillsBuilder;
import com.cat.simple.ai.langchain4j.store.DbMemoryStore;
import com.cat.simple.ai.langchain4j.tool.SecurityContextToolExecutor;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.tools.file.FileParseTools;
import com.cat.simple.ai.tools.system.CommandTools;
import com.cat.simple.ai.tools.system.SystemTools;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.tool.AiServiceTool;
import dev.langchain4j.skills.Skill;
import dev.langchain4j.skills.Skills;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * LangChain4j {@link AiServices} 组装器。
 * <p>
 * 负责将动态模型、数据库会话记忆、内置技能（Skills）、系统/文件/命令工具以及输入输出守卫组装为声明式 AI 服务代理。
 */
@Component
@RequiredArgsConstructor
public class AiServicesBuilder {

    private final DbMemoryStore dbMemoryStore;
    private final SystemTools systemTools;
    private final CommandTools commandTools;
    private final FileParseTools fileParseTools;
    private final ModelBuilder modelBuilder;
    private final Skill emojiSkill;
    private final SkillsBuilder skillsBuilder;
    private final SystemInputGuardrail systemInputGuardrail;
    private final SystemOutputGuardrail systemOutputGuardrail;
    private final AiProperties aiProperties;

    /**
     * 按已解析模型配置构建声明式 AI 服务代理
     */
    public <T> T makeAiService(AiResolvedModel resolvedModel, Class<T> aiServiceType, String systemPrompt) {
        ChatModel chatModel = modelBuilder.makeChatModel(resolvedModel);
        StreamingChatModel streamingChatModel = modelBuilder.makeStreamingChatModel(resolvedModel);
        return makeAiService(chatModel, streamingChatModel, aiServiceType, systemPrompt);
    }

    /**
     * 按给定的同步与流式模型实例构建声明式 AI 服务代理
     */
    public <T> T makeAiService(ChatModel chatModel,
                               StreamingChatModel streamingChatModel,
                               Class<T> aiServiceType,
                               String systemPrompt) {
        Skills skills = skillsBuilder.makeSkills(emojiSkill);

        AiServices<T> builder = AiServices.builder(aiServiceType);
        builder.chatModel(chatModel);
        builder.streamingChatModel(streamingChatModel);

        String skillsPrompt = "You have access to the following skills:\n" + skills.formatAvailableSkills();
        if (StringUtils.hasText(systemPrompt)) {
            builder.systemMessage(systemPrompt + "\n" + skillsPrompt);
        } else {
            builder.systemMessage(skillsPrompt);
        }

        int maxMessages = Math.max(2, aiProperties.getMaxMemoryMessages());
        builder.chatMemoryProvider(memoryId -> MessageWindowChatMemory.builder()
                .id(memoryId)
                .chatMemoryStore(dbMemoryStore)
                .alwaysKeepSystemMessageFirst(true)
                .maxMessages(maxMessages)
                .build());

        List<AiServiceTool> enabledTools = new ArrayList<>();
        enabledTools.addAll(SecurityContextToolExecutor.wrapBeanTools(systemTools));
        if (aiProperties.isCommandToolEnabled()) {
            enabledTools.addAll(SecurityContextToolExecutor.wrapBeanTools(commandTools));
        }
        enabledTools.addAll(SecurityContextToolExecutor.wrapBeanTools(fileParseTools));
        builder.tools(enabledTools);

        builder.toolProvider(SecurityContextToolExecutor.wrapToolProvider(skills.toolProvider()));
        builder.maxToolCallingRoundTrips(Math.max(1, aiProperties.getMaxToolCallingRoundTrips()));
        builder.inputGuardrails(systemInputGuardrail);
        builder.outputGuardrails(systemOutputGuardrail);
        return builder.build();
    }

}
