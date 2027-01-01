package com.cat.simple.process.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.process.model.dto.ApprovalTaskQueryDTO;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.dto.ProcessTaskAddSignDTO;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.dto.ProcessTaskClaimDTO;
import com.cat.simple.process.model.dto.ProcessTaskCopyDTO;
import com.cat.simple.process.model.dto.ProcessTaskDelegateDTO;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.dto.ProcessTaskRejectDTO;
import com.cat.simple.process.model.dto.ProcessTaskResolveDelegateDTO;
import com.cat.simple.process.model.dto.ProcessTaskTransferDTO;
import com.cat.simple.process.model.vo.ApprovalTaskCountsVO;
import com.cat.simple.process.model.vo.BackConfigVO;
import com.cat.simple.process.model.vo.BackTargetNodeVO;
import com.cat.simple.process.model.vo.ProcessTaskVO;
import com.cat.simple.system.model.vo.UserSelectorVO;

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
     * 审批中心·待审批 / 待认领 / 我委派的任务分页
     */
    PageResult<ProcessTaskVO> queryApprovalTaskPage(ApprovalTaskQueryDTO query);

    /**
     * 审批中心·Tab 角标计数（待审批 / 待认领 / 我委派的 / 未读抄送）
     */
    ApprovalTaskCountsVO getApprovalCounts(String processCategory);

    /**
     * 弹窗按需加载转办/委派/抄送/加签候选人列表（仅 {@code candidate_pool / specified} 范围）
     */
    List<UserSelectorVO> getActionCandidates(String taskId, String action);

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
     * 转办任务给目标审批人
     */
    void transfer(ProcessTaskTransferDTO dto);

    /**
     * 委派任务给目标受托人
     */
    void delegate(ProcessTaskDelegateDTO dto);

    /**
     * 受托人回复委派，将任务归还原委派人
     */
    void resolveDelegate(ProcessTaskResolveDelegateDTO dto);

    /**
     * 任务办理页手动抄送（不改变任务状态与表单数据）
     */
    void copy(ProcessTaskCopyDTO dto);

    /**
     * 任务办理页加签（支持前加签、后加签与多实例并加签）
     */
    void addSign(ProcessTaskAddSignDTO dto);

    /**
     * 查询当前任务可驳回的历史目标节点列表
     */
    List<BackTargetNodeVO> getAvailableBackTargets(String taskId);

    /**
     * 查询当前任务的驳回配置
     */
    BackConfigVO getBackConfig(String taskId);

}
