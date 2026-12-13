package com.cat.simple.process.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.process.model.dto.ProcessDraftSaveDTO;
import com.cat.simple.process.model.dto.ProcessInstanceQueryDTO;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.dto.ProcessTaskClaimDTO;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.dto.ProcessTaskRejectDTO;
import com.cat.simple.process.model.vo.BackConfigVO;
import com.cat.simple.process.model.vo.BackTargetNodeVO;
import com.cat.simple.process.model.vo.ProcessInstanceDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;

import java.util.List;

/**
 * 流程实例与任务办理服务接口
 */
public interface ProcessInstanceService {

    /**
     * 保存或更新流程草稿
     */
    ProcessInstanceVO saveDraft(ProcessDraftSaveDTO dto);

    /**
     * 同步发起流程并返回已创建的流程实例视图
     */
    ProcessInstanceVO start(ProcessStartDTO dto);

    /**
     * 认领待认领任务
     */
    void claim(ProcessTaskClaimDTO dto);

    /**
     * 审批通过当前任务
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
     * 按视角分页查询流程实例（草稿 / 我发起 / 待办 / 待认领 / 我已办 / 申请中心待办）
     */
    PageResult<ProcessInstanceVO> queryPage(ProcessInstanceQueryDTO query);

    /**
     * 查询流程实例或待办任务详情（仅发起人 / 当前待办或候选人 / 历史参与人 / 管理员可查看）
     */
    ProcessInstanceDetailVO info(Integer id, String taskId);

    /**
     * 查询当前任务可驳回的历史目标节点列表
     */
    List<BackTargetNodeVO> getAvailableBackTargets(String taskId);

    /**
     * 查询当前任务的驳回配置
     */
    BackConfigVO getBackConfig(String taskId);

}
