package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.process.model.entity.ProcessDefinitionBytearrayDO;
import org.apache.ibatis.annotations.Param;

/**
 * 流程定义 BPMN 与画布快照表 Mapper
 */
public interface ProcessDefinitionBytearrayMapper extends BaseMapper<ProcessDefinitionBytearrayDO> {

    int deleteByDefAndVersion(@Param("processDefinitionId") Integer processDefinitionId,
                              @Param("version") String version);

    int deleteAllByDef(@Param("processDefinitionId") Integer processDefinitionId);

    int copyVersion(@Param("processDefinitionId") Integer processDefinitionId,
                    @Param("sourceVersion") String sourceVersion,
                    @Param("targetVersion") String targetVersion);

}
