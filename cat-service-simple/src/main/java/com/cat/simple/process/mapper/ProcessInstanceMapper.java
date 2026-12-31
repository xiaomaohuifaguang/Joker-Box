package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.entity.ProcessInstanceRow;
import com.cat.simple.process.model.entity.ProcessStatusCountRow;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 流程实例表 Mapper（专注流程实例级查询与统计）
 */
public interface ProcessInstanceMapper extends BaseMapper<ProcessInstanceDO> {

    /**
     * 申请中心·我的申请流程分页（draft / running / all 共用，非空 lockedStatus 锁定状态）
     */
    IPage<ProcessInstanceRow> selectMyStartedPage(IPage<?> page,
                                                  @Param("param") ProcessQueryBaseDTO param,
                                                  @Param("lockedStatus") String lockedStatus,
                                                  @Param("userId") String userId);

    /**
     * 审批中心·我已办流程分页（按当前用户最后一次办结时间倒序）
     */
    IPage<ProcessInstanceRow> selectApprovalDonePage(IPage<?> page,
                                                     @Param("param") ProcessQueryBaseDTO param,
                                                     @Param("userId") String userId);

    /**
     * 按流程状态分组统计当前用户在指定分类下的草稿与审批中数量
     */
    List<ProcessStatusCountRow> countMyStartedByStatus(@Param("processCategory") String processCategory,
                                                       @Param("userId") String userId);

    ProcessInstanceRow selectInstanceById(@Param("id") Integer id);

}
