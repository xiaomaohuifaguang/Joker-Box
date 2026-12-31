package com.cat.simple.process.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.process.model.dto.ApplicationInstanceQueryDTO;
import com.cat.simple.process.model.dto.ProcessDraftSaveDTO;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.vo.ApplicationCountsVO;
import com.cat.simple.process.model.vo.ProcessInstanceDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;

/**
 * 流程实例生命周期与实例级查询服务接口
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
     * 申请中心·我的申请流程分页（draft / running / all）
     */
    PageResult<ProcessInstanceVO> queryApplicationPage(ApplicationInstanceQueryDTO query);

    /**
     * 申请中心·Tab 角标计数（待重提 / 草稿 / 审批中）
     */
    ApplicationCountsVO getApplicationCounts(String processCategory);

    /**
     * 审批中心·我已办流程分页（按当前用户最后一次办结时间倒序）
     */
    PageResult<ProcessInstanceVO> queryApprovalDonePage(ProcessQueryBaseDTO query);

    /**
     * 查询流程实例或待办任务详情（仅发起人 / 当前待办或候选人 / 历史参与人 / 管理员可查看）
     */
    ProcessInstanceDetailVO info(Integer id, String taskId);

}
