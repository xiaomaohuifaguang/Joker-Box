package com.cat.simple.ai.langchain4j.skill;

import dev.langchain4j.skills.Skill;
import dev.langchain4j.skills.Skills;
import org.springframework.stereotype.Component;

/**
 * LangChain4j 技能集组装器
 */
@Component
public class SkillsBuilder {

    /**
     * 将一个或多个技能组装为可注入 {@code AiServices} 的技能集
     */
    public Skills makeSkills(Skill... skills) {
        return Skills.builder().skills(skills).build();
    }

}
