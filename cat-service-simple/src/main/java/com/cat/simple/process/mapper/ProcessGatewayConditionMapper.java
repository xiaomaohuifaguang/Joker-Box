package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.process.model.entity.ProcessGatewayConditionDO;
import org.apache.ibatis.annotations.Param;

/**
 * 流程网关条件配置表 Mapper
 */
public interface ProcessGatewayConditionMapper extends BaseMapper<ProcessGatewayConditionDO> {

    int deleteByDefAndVersion(@Param("processDefinitionId") Integer processDefinitionId,
                              @Param("version") String version);

    int deleteAllByDef(@Param("processDefinitionId") Integer processDefinitionId);

}
