package com.cat.simple.process.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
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
import com.cat.simple.process.service.ProcessInstanceService;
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

/**
 * 流程实例控制器（草稿暂存、发起、实例详情及流程实例级分页与统计）
 */
@RestController
@RequestMapping("/processInstance")
@RequiredArgsConstructor
@Tag(name = "流程实例管理", description = "草稿暂存、流程发起、详情轨迹及流程实例级分页查询接口")
public class ProcessInstanceController {

    private final ProcessInstanceService processInstanceService;

    @PostMapping("/saveDraft")
    @Operation(summary = "保存或更新流程草稿")
    public HttpResult<ProcessInstanceVO> saveDraft(@Valid @RequestBody ProcessDraftSaveDTO dto) {
        return HttpResult.back(processInstanceService.saveDraft(dto));
    }

    @PostMapping("/start")
    @Operation(summary = "发起流程（同步执行并返回已创建实例）")
    public HttpResult<ProcessInstanceVO> start(@Valid @RequestBody ProcessStartDTO dto) {
        return HttpResult.back(processInstanceService.start(dto));
    }

    @PostMapping("/application/page")
    @Operation(summary = "申请中心·我的申请流程分页（draft / running / all）")
    public HttpResult<PageResult<ProcessInstanceVO>> applicationPage(
            @Valid @RequestBody ApplicationInstanceQueryDTO query) {
        return HttpResult.back(processInstanceService.queryApplicationPage(query));
    }

    @GetMapping("/application/counts")
    @Operation(summary = "申请中心·Tab 角标计数（待重提 / 草稿 / 审批中）")
    public HttpResult<ApplicationCountsVO> applicationCounts(
            @Parameter(description = "流程分类编码（default / oa，必填）", required = true)
            @RequestParam String processCategory) {
        return HttpResult.back(processInstanceService.getApplicationCounts(processCategory));
    }

    @PostMapping("/approval/donePage")
    @Operation(summary = "审批中心·我已办流程分页")
    public HttpResult<PageResult<ProcessInstanceVO>> approvalDonePage(
            @Valid @RequestBody ProcessQueryBaseDTO query) {
        return HttpResult.back(processInstanceService.queryApprovalDonePage(query));
    }

    @PostMapping("/approval/ccPage")
    @Operation(summary = "审批中心·抄送我的分页列表")
    public HttpResult<PageResult<ProcessCcVO>> approvalCcPage(
            @Valid @RequestBody ProcessCcQueryDTO query) {
        return HttpResult.back(processInstanceService.queryApprovalCcPage(query));
    }

    @PostMapping("/approval/ccRead")
    @Operation(summary = "标记单条抄送已读（幂等）")
    public HttpResult<Void> approvalCcRead(@Valid @RequestBody ProcessCcReadDTO dto) {
        processInstanceService.markCcRead(dto);
        return HttpResult.back();
    }

    @PostMapping("/approval/ccReadAll")
    @Operation(summary = "按流程分类一键全部标记抄送已读")
    public HttpResult<Void> approvalCcReadAll(@Valid @RequestBody ProcessCcReadAllDTO dto) {
        processInstanceService.markAllCcRead(dto);
        return HttpResult.back();
    }

    @GetMapping("/info")
    @Operation(summary = "查询流程实例或任务详情（纯只读）")
    public HttpResult<ProcessInstanceDetailVO> info(
            @Parameter(description = "流程实例业务 ID", required = true) @RequestParam Integer id,
            @Parameter(description = "当前办理任务 ID（可选）") @RequestParam(required = false) String taskId) {
        return HttpResult.back(processInstanceService.info(id, taskId));
    }

}
