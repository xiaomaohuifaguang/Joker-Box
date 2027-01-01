package com.cat.simple.process.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.process.model.dto.ApplicationInstanceQueryDTO;
import com.cat.simple.process.model.dto.ProcessCcQueryDTO;
import com.cat.simple.process.model.dto.ProcessCcReadAllDTO;
import com.cat.simple.process.model.dto.ProcessCcReadDTO;
import com.cat.simple.process.model.dto.ProcessDraftSaveDTO;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.vo.ApplicationCountsVO;
import com.cat.simple.process.model.vo.ProcessCcVO;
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
     * 审批中心·抄送我的分页（每人每实例唯一，按最近抄送时间倒序）
     */
    PageResult<ProcessCcVO> queryApprovalCcPage(ProcessCcQueryDTO query);

    /**
     * 标记当前用户指定流程实例的抄送记录为已读（幂等）
     */
    void markCcRead(ProcessCcReadDTO dto);

    /**
     * 按流程分类一键将当前用户的全部未读抄送标记为已读
     */
    void markAllCcRead(ProcessCcReadAllDTO dto);

    /**
     * 查询流程实例或待办任务详情（纯只读；仅发起人 / 当前待办或候选人 / 历史参与人 / 被抄送人 / 管理员可查看）
     */
    ProcessInstanceDetailVO info(Integer id, String taskId);

}
