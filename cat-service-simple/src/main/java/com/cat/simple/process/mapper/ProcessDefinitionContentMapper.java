package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.process.model.entity.ProcessDefinitionContentDO;
import org.apache.ibatis.annotations.Param;

/**
 * 流程定义版本内容表 Mapper（1:1 共享主键 {@code version_id}）
 */
public interface ProcessDefinitionContentMapper extends BaseMapper<ProcessDefinitionContentDO> {

    int deleteAllByDef(@Param("processDefinitionId") Integer processDefinitionId);

}
