package com.cat.simple.ai.service;

import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.simple.ai.model.dto.AiSystemPromptCreateDTO;
import com.cat.simple.ai.model.dto.AiSystemPromptUpdateDTO;
import com.cat.simple.ai.model.vo.AiSystemPromptVO;

/**
 * AI 系统级提示词服务接口
 */
public interface AiSystemPromptService {

    /**
     * 新增系统提示词
     */
    Integer add(AiSystemPromptCreateDTO dto);

    /**
     * 删除系统提示词
     */
    void delete(Integer id);

    /**
     * 修改系统提示词（同步更新描述、正文与更新时间）
     */
    void update(AiSystemPromptUpdateDTO dto);

    /**
     * 查询系统提示词详情（不存在时抛出业务异常）
     */
    AiSystemPromptVO info(Integer id);

    /**
     * 安全查询系统提示词正文（ID 为空或记录不存在时返回 {@code null}，供对话默认提示词兜底）
     */
    String findPromptTextOrNull(Integer id);

    /**
     * 分页查询系统提示词列表
     */
    PageResult<AiSystemPromptVO> queryPage(PageQuery query);

}
