package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.entity.ProcessTaskRow;
import org.apache.ibatis.annotations.Param;

/**
 * 流程运行时任务只读联合查询 Mapper（以 Flowable {@code ACT_RU_TASK} 为驱动表）
 */
public interface ProcessTaskMapper {

    /**
     * 申请中心·驳回至 {@code applyNode} 的待重提任务分页
     */
    IPage<ProcessTaskRow> selectApplyPendingTaskPage(IPage<?> page,
                                                     @Param("param") ProcessQueryBaseDTO param,
                                                     @Param("userId") String userId);

    /**
     * 审批中心·待审批任务分页（排除 {@code applyNode}）
     */
    IPage<ProcessTaskRow> selectApprovalTodoTaskPage(IPage<?> page,
                                                     @Param("param") ProcessQueryBaseDTO param,
                                                     @Param("userId") String userId);

    /**
     * 审批中心·待认领任务分页（{@code ACT_RU_IDENTITYLINK} semi-join 防重并命中用户索引）
     */
    IPage<ProcessTaskRow> selectApprovalToClaimTaskPage(IPage<?> page,
                                                        @Param("param") ProcessQueryBaseDTO param,
                                                        @Param("userId") String userId);

    /**
     * 审批中心·我委派的待回复任务分页（{@code OWNER_ = userId AND DELEGATION_ = 'PENDING'}）
     */
    IPage<ProcessTaskRow> selectApprovalDelegatedTaskPage(IPage<?> page,
                                                          @Param("param") ProcessQueryBaseDTO param,
                                                          @Param("userId") String userId);

    /**
     * 统计指定分类下当前用户的申请中心待重提任务数
     */
    long countApplyPendingTasks(@Param("processCategory") String processCategory,
                                @Param("userId") String userId);

    /**
     * 统计指定分类下当前用户的审批待办任务数
     */
    long countApprovalTodoTasks(@Param("processCategory") String processCategory,
                                @Param("userId") String userId);

    /**
     * 统计指定分类下当前用户的审批待认领任务数
     */
    long countApprovalToClaimTasks(@Param("processCategory") String processCategory,
                                   @Param("userId") String userId);

    /**
     * 统计指定分类下当前用户委派出去的待回复任务数
     */
    long countApprovalDelegatedTasks(@Param("processCategory") String processCategory,
                                     @Param("userId") String userId);

}
