package com.cat.simple.ai.langchain4j.skill;

import dev.langchain4j.skills.ClassPathSkillLoader;
import dev.langchain4j.skills.Skill;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AI 内置技能注册配置（从类路径 {@code skills/} 目录加载技能定义）
 */
@Configuration
public class CatSkills {

    /**
     * 表情对话风格技能（加载自 {@code classpath:skills/emoji-style}）
     */
    @Bean
    public Skill emojiSkill() {
        return ClassPathSkillLoader.loadSkill("skills/emoji-style");
    }

}
