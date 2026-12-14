package com.cat.simple.systemprompt.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.systemprompt.model.dto.SystemPromptQueryDTO;
import com.cat.simple.systemprompt.model.entity.SystemPromptDO;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

/**
 * 系统提示表 Mapper
 */
public interface SystemPromptMapper extends BaseMapper<SystemPromptDO> {

    /**
     * 条件分页查询未删除的系统提示
     */
    IPage<SystemPromptDO> selectSystemPromptPage(Page<SystemPromptDO> page,
                                                 @Param("param") SystemPromptQueryDTO param,
                                                 @Param("now") LocalDateTime now);

}
