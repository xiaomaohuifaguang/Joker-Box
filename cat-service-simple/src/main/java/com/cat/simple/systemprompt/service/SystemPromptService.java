package com.cat.simple.systemprompt.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.systemprompt.model.dto.SystemPromptCreateDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptQueryDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptUpdateDTO;
import com.cat.simple.systemprompt.model.vo.SystemPromptVO;

import java.util.List;

/**
 * 系统提示管理服务接口
 */
public interface SystemPromptService {

    /**
     * 新增系统提示并返回主键 ID
     */
    Integer add(SystemPromptCreateDTO dto);

    /**
     * 修改系统提示
     */
    void update(SystemPromptUpdateDTO dto);

    /**
     * 逻辑删除系统提示
     */
    void remove(Integer id);

    /**
     * 查询系统提示详情（自动回填创建人名称）
     */
    SystemPromptVO info(Integer id);

    /**
     * 分页查询系统提示列表（批量回填创建人名称）
     */
    PageResult<SystemPromptVO> queryPage(SystemPromptQueryDTO query);

    /**
     * 查询当前生效中（未过期且未删除）的系统提示列表
     */
    List<SystemPromptVO> listActive();

}
