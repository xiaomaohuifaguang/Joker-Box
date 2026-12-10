package com.cat.simple.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.model.page.PageQuery;
import com.cat.simple.ai.model.entity.AiSystemPromptDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * AI 系统提示词数据访问层
 */
@Mapper
public interface AiSystemPromptMapper extends BaseMapper<AiSystemPromptDO> {

    IPage<AiSystemPromptDO> selectPromptPage(Page<AiSystemPromptDO> page, @Param("param") PageQuery param);

}
