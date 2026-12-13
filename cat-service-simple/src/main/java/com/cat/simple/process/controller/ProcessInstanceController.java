package com.cat.simple.process.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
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

import java.util.List;

/**
 * 流程实例与任务办理控制器
 */
@RestController
@RequestMapping("/processInstance")
@RequiredArgsConstructor
@Tag(name = "流程实例管理", description = "草稿暂存、流程发起、认领/通过/拒绝/驳回及待办轨迹查询接口")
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

    @PostMapping("/claim")
    @Operation(summary = "认领待办任务")
    public HttpResult<Void> claim(@Valid @RequestBody ProcessTaskClaimDTO dto) {
        processInstanceService.claim(dto);
        return HttpResult.back();
    }

    @PostMapping("/pass")
    @Operation(summary = "审批通过任务")
    public HttpResult<Void> pass(@Valid @RequestBody ProcessTaskPassDTO dto) {
        processInstanceService.pass(dto);
        return HttpResult.back();
    }

    @PostMapping("/reject")
    @Operation(summary = "拒绝任务并终止流程")
    public HttpResult<Void> reject(@Valid @RequestBody ProcessTaskRejectDTO dto) {
        processInstanceService.reject(dto);
        return HttpResult.back();
    }

    @PostMapping("/back")
    @Operation(summary = "驳回/退回任务")
    public HttpResult<Void> back(@Valid @RequestBody ProcessTaskBackDTO dto) {
        processInstanceService.back(dto);
        return HttpResult.back();
    }

    @PostMapping("/queryPage")
    @Operation(summary = "多视角分页查询流程实例")
    public HttpResult<PageResult<ProcessInstanceVO>> queryPage(
            @RequestBody(required = false) ProcessInstanceQueryDTO query) {
        return HttpResult.back(processInstanceService.queryPage(query));
    }

    @GetMapping("/info")
    @Operation(summary = "查询流程实例或任务详情")
    public HttpResult<ProcessInstanceDetailVO> info(
            @Parameter(description = "流程实例业务 ID", required = true) @RequestParam Integer id,
            @Parameter(description = "当前办理任务 ID（可选）") @RequestParam(required = false) String taskId) {
        return HttpResult.back(processInstanceService.info(id, taskId));
    }

    @GetMapping("/availableBackTargets")
    @Operation(summary = "查询任务可驳回的历史目标节点列表")
    public HttpResult<List<BackTargetNodeVO>> availableBackTargets(
            @Parameter(description = "Flowable 任务 ID", required = true) @RequestParam String taskId) {
        return HttpResult.back(processInstanceService.getAvailableBackTargets(taskId));
    }

    @GetMapping("/backConfig")
    @Operation(summary = "查询任务驳回配置")
    public HttpResult<BackConfigVO> backConfig(
            @Parameter(description = "Flowable 任务 ID", required = true) @RequestParam String taskId) {
        return HttpResult.back(processInstanceService.getBackConfig(taskId));
    }

}
