package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.process.model.dto.ProcessInstanceQueryDTO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.entity.ProcessInstanceRow;
import org.apache.ibatis.annotations.Param;

/**
 * 流程实例表 Mapper
 */
public interface ProcessInstanceMapper extends BaseMapper<ProcessInstanceDO> {

    IPage<ProcessInstanceRow> selectInstancePage(IPage<?> page,
                                                 @Param("param") ProcessInstanceQueryDTO param,
                                                 @Param("type") String type,
                                                 @Param("userId") String userId);

    ProcessInstanceRow selectInstanceById(@Param("id") Integer id);

}
