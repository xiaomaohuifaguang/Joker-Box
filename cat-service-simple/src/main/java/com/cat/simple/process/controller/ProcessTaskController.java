package com.cat.simple.process.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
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
import com.cat.simple.process.service.ProcessTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 流程任务控制器（运行时任务分页、角标统计、驳回配置及任务办理动作）
 */
@RestController
@RequestMapping("/processTask")
@RequiredArgsConstructor
@Tag(name = "流程任务管理", description = "待办/待认领/待重提任务分页、角标统计与认领/通过/拒绝/驳回接口")
public class ProcessTaskController {

    private final ProcessTaskService processTaskService;

    @PostMapping("/application/page")
    @Operation(summary = "申请中心·驳回待重提任务分页")
    public HttpResult<PageResult<ProcessTaskVO>> applicationPage(
            @Valid @RequestBody ProcessQueryBaseDTO query) {
        return HttpResult.back(processTaskService.queryApplicationTaskPage(query));
    }

    @PostMapping("/approval/page")
    @Operation(summary = "审批中心·待审批/待认领/我委派的任务分页（todo / to_claim / delegated）")
    public HttpResult<PageResult<ProcessTaskVO>> approvalPage(
            @Valid @RequestBody ApprovalTaskQueryDTO query) {
        return HttpResult.back(processTaskService.queryApprovalTaskPage(query));
    }

    @GetMapping("/approval/counts")
    @Operation(summary = "审批中心·Tab 角标计数（待审批 / 待认领 / 我委派的 / 未读抄送）")
    public HttpResult<ApprovalTaskCountsVO> approvalCounts(
            @Parameter(description = "流程分类编码（default / oa，必填）", required = true)
            @RequestParam String processCategory) {
        return HttpResult.back(processTaskService.getApprovalCounts(processCategory));
    }

    @GetMapping("/actionCandidates")
    @Operation(summary = "弹窗懒加载转办/委派/抄送/加签候选人列表（仅 candidate_pool / specified 范围）")
    public HttpResult<List<UserSelectorVO>> actionCandidates(
            @Parameter(description = "Flowable 任务 ID", required = true) @RequestParam String taskId,
            @Parameter(description = "操作类型（transfer / delegate / copy / add_sign）", required = true) @RequestParam String action) {
        return HttpResult.back(processTaskService.getActionCandidates(taskId, action));
    }

    @PostMapping("/claim")
    @Operation(summary = "认领待办任务")
    public HttpResult<Void> claim(@Valid @RequestBody ProcessTaskClaimDTO dto) {
        processTaskService.claim(dto);
        return HttpResult.back();
    }

    @PostMapping("/pass")
    @Operation(summary = "审批通过任务（含申请中心驳回重提）")
    public HttpResult<Void> pass(@Valid @RequestBody ProcessTaskPassDTO dto) {
        processTaskService.pass(dto);
        return HttpResult.back();
    }

    @PostMapping("/reject")
    @Operation(summary = "拒绝任务并终止流程")
    public HttpResult<Void> reject(@Valid @RequestBody ProcessTaskRejectDTO dto) {
        processTaskService.reject(dto);
        return HttpResult.back();
    }

    @PostMapping("/back")
    @Operation(summary = "驳回/退回任务")
    public HttpResult<Void> back(@Valid @RequestBody ProcessTaskBackDTO dto) {
        processTaskService.back(dto);
        return HttpResult.back();
    }

    @PostMapping("/transfer")
    @Operation(summary = "转办任务给目标审批人")
    public HttpResult<Void> transfer(@Valid @RequestBody ProcessTaskTransferDTO dto) {
        processTaskService.transfer(dto);
        return HttpResult.back();
    }

    @PostMapping("/delegate")
    @Operation(summary = "委派任务给目标受托人")
    public HttpResult<Void> delegate(@Valid @RequestBody ProcessTaskDelegateDTO dto) {
        processTaskService.delegate(dto);
        return HttpResult.back();
    }

    @PostMapping("/resolveDelegate")
    @Operation(summary = "受托人回复委派并归还原委派人")
    public HttpResult<Void> resolveDelegate(@Valid @RequestBody ProcessTaskResolveDelegateDTO dto) {
        processTaskService.resolveDelegate(dto);
        return HttpResult.back();
    }

    @PostMapping("/copy")
    @Operation(summary = "任务办理页手动抄送（含申请中心驳回重提页，不改变任务状态与表单数据）")
    public HttpResult<Void> copy(@Valid @RequestBody ProcessTaskCopyDTO dto) {
        processTaskService.copy(dto);
        return HttpResult.back();
    }

    @PostMapping("/addSign")
    @Operation(summary = "任务办理页加签（支持前加签、后加签与多实例并加签）")
    public HttpResult<Void> addSign(@Valid @RequestBody ProcessTaskAddSignDTO dto) {
        processTaskService.addSign(dto);
        return HttpResult.back();
    }

    @GetMapping("/availableBackTargets")
    @Operation(summary = "查询任务可驳回的历史目标节点列表")
    public HttpResult<List<BackTargetNodeVO>> availableBackTargets(
            @Parameter(description = "Flowable 任务 ID", required = true) @RequestParam String taskId) {
        return HttpResult.back(processTaskService.getAvailableBackTargets(taskId));
    }

    @GetMapping("/backConfig")
    @Operation(summary = "查询任务驳回配置")
    public HttpResult<BackConfigVO> backConfig(
            @Parameter(description = "Flowable 任务 ID", required = true) @RequestParam String taskId) {
        return HttpResult.back(processTaskService.getBackConfig(taskId));
    }

}
