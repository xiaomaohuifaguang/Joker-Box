package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.process.model.entity.ProcessNodeFieldPermissionDO;
import org.apache.ibatis.annotations.Param;

/**
 * 流程节点字段权限表 Mapper
 */
public interface ProcessNodeFieldPermissionMapper extends BaseMapper<ProcessNodeFieldPermissionDO> {

    int deleteByDefAndVersion(@Param("processDefinitionId") Integer processDefinitionId,
                              @Param("version") String version);

    int deleteAllByDef(@Param("processDefinitionId") Integer processDefinitionId);

    int copyVersion(@Param("processDefinitionId") Integer processDefinitionId,
                    @Param("sourceVersion") String sourceVersion,
                    @Param("targetVersion") String targetVersion);

}
