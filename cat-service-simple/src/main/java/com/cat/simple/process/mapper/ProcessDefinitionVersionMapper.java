package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.process.model.entity.ProcessDefinitionVersionDO;
import org.apache.ibatis.annotations.Param;

/**
 * 流程定义版本元数据表 Mapper
 */
public interface ProcessDefinitionVersionMapper extends BaseMapper<ProcessDefinitionVersionDO> {

    int deleteByDefAndVersion(@Param("processDefinitionId") Integer processDefinitionId,
                              @Param("version") String version);

    int deleteAllByDef(@Param("processDefinitionId") Integer processDefinitionId);

}
