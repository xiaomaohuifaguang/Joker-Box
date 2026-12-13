package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.process.model.dto.ProcessDefinitionQueryDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import org.apache.ibatis.annotations.Param;

/**
 * 流程定义表 Mapper
 */
public interface ProcessDefinitionMapper extends BaseMapper<ProcessDefinitionDO> {

    IPage<ProcessDefinitionDO> selectDefinitionPage(IPage<?> page, @Param("param") ProcessDefinitionQueryDTO param);

    ProcessDefinitionDO selectByIdWithVersion(@Param("id") Integer id, @Param("version") String version);

}
