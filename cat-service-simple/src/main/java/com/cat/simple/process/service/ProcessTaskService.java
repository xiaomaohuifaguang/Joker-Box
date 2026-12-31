package com.cat.simple.process.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.process.model.dto.ApprovalTaskQueryDTO;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.dto.ProcessTaskClaimDTO;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.dto.ProcessTaskRejectDTO;
import com.cat.simple.process.model.vo.ApprovalTaskCountsVO;
import com.cat.simple.process.model.vo.BackConfigVO;
import com.cat.simple.process.model.vo.BackTargetNodeVO;
import com.cat.simple.process.model.vo.ProcessTaskVO;

import java.util.List;

/**
 * 流程运行时任务查询与办理服务接口
 */
public interface ProcessTaskService {

    /**
     * 申请中心·驳回待重提任务分页
     */
    PageResult<ProcessTaskVO> queryApplicationTaskPage(ProcessQueryBaseDTO query);

    /**
     * 审批中心·待审批 / 待认领任务分页
     */
    PageResult<ProcessTaskVO> queryApprovalTaskPage(ApprovalTaskQueryDTO query);

    /**
     * 审批中心·Tab 角标计数（待审批 / 待认领）
     */
    ApprovalTaskCountsVO getApprovalCounts(String processCategory);

    /**
     * 认领待认领任务
     */
    void claim(ProcessTaskClaimDTO dto);

    /**
     * 审批通过当前任务（含申请中心驳回重提）
     */
    void pass(ProcessTaskPassDTO dto);

    /**
     * 拒绝当前任务并终止流程实例
     */
    void reject(ProcessTaskRejectDTO dto);

    /**
     * 驳回/退回当前任务到目标节点
     */
    void back(ProcessTaskBackDTO dto);

    /**
     * 查询当前任务可驳回的历史目标节点列表
     */
    List<BackTargetNodeVO> getAvailableBackTargets(String taskId);

    /**
     * 查询当前任务的驳回配置
     */
    BackConfigVO getBackConfig(String taskId);

}
