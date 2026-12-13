package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.process.model.entity.ProcessHandleInfoDO;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 流程处理记录表 Mapper
 */
public interface ProcessHandleInfoMapper extends BaseMapper<ProcessHandleInfoDO> {

    List<ProcessHandleInfoDO> selectByProcessInstanceId(@Param("processInstanceId") Integer processInstanceId);

    Integer selectMaxRound(@Param("processInstanceId") Integer processInstanceId,
                           @Param("taskDefinitionKey") String taskDefinitionKey);

    LocalDateTime selectLatestHandleTime(@Param("processInstanceId") Integer processInstanceId,
                                         @Param("taskDefinitionKey") String taskDefinitionKey,
                                         @Param("round") Integer round);

}
