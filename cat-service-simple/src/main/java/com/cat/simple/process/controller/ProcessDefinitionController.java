package com.cat.simple.process.controller;

import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.process.model.dto.CandidatePoolPreviewDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionCreateDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionQueryDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionRollbackDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionUpdateDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionValidateDTO;
import com.cat.simple.process.model.vo.CandidatePoolPreviewVO;
import com.cat.simple.process.model.vo.ProcessDefinitionDetailVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVersionVO;
import com.cat.simple.process.model.vo.ProcessStartInfoVO;
import com.cat.simple.process.model.vo.ProcessValidationResultVO;
import com.cat.simple.process.service.ProcessDefinitionService;
import com.cat.simple.system.model.vo.UserSelectorVO;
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
 * 流程定义管理控制器
 */
@RestController
@RequestMapping("/processDefinition")
@RequiredArgsConstructor
@Tag(name = "流程定义管理", description = "流程设计、版本发布、停用回滚与发起配置接口")
public class ProcessDefinitionController {

    private final ProcessDefinitionService processDefinitionService;

    @PostMapping("/add")
    @Operation(summary = "新增流程定义草稿")
    public HttpResult<ProcessDefinitionDetailVO> add(@Valid @RequestBody ProcessDefinitionCreateDTO dto) {
        return HttpResult.back(processDefinitionService.add(dto));
    }

    @PostMapping("/save")
    @Operation(summary = "保存流程定义草稿")
    public HttpResult<ProcessDefinitionDetailVO> save(@Valid @RequestBody ProcessDefinitionUpdateDTO dto) {
        return HttpResult.back(processDefinitionService.save(dto));
    }

    @PostMapping("/validate")
    @Operation(summary = "画布发布预校验（只读不落库，返回全量错误与风险警告）")
    public HttpResult<ProcessValidationResultVO> validate(@RequestBody(required = false) ProcessDefinitionValidateDTO dto) {
        return HttpResult.back(processDefinitionService.validate(dto));
    }

    @PostMapping("/deploy")
    @Operation(summary = "部署发布流程定义")
    public HttpResult<ProcessDefinitionDetailVO> deploy(
            @Parameter(description = "流程定义 ID", required = true) @RequestParam Integer id,
            @Parameter(description = "版本发布说明（可选）") @RequestParam(required = false) String publishRemark) {
        return HttpResult.back(processDefinitionService.deploy(id, publishRemark));
    }

    @PostMapping("/remove")
    @Operation(summary = "删除从未发布过的草稿流程定义")
    public HttpResult<Void> remove(
            @Parameter(description = "流程定义 ID", required = true) @RequestParam Integer id) {
        processDefinitionService.remove(id);
        return HttpResult.back();
    }

    @PostMapping("/stop")
    @Operation(summary = "停用已发布流程定义")
    public HttpResult<Void> stop(
            @Parameter(description = "流程定义 ID", required = true) @RequestParam Integer id) {
        processDefinitionService.stop(id);
        return HttpResult.back();
    }

    @PostMapping("/rollback")
    @Operation(summary = "回滚流程定义到指定历史版本")
    public HttpResult<ProcessDefinitionDetailVO> rollback(@Valid @RequestBody ProcessDefinitionRollbackDTO dto) {
        return HttpResult.back(processDefinitionService.rollback(dto));
    }

    @GetMapping("/info")
    @Operation(summary = "查询流程定义详情")
    public HttpResult<ProcessDefinitionDetailVO> info(
            @Parameter(description = "流程定义 ID", required = true) @RequestParam Integer id,
            @Parameter(description = "版本号（可选；留空时已发布读当前版本，草稿/停用读 DRAFT）")
            @RequestParam(required = false) String version) {
        return HttpResult.back(processDefinitionService.info(id, version));
    }

    @PostMapping("/queryPage")
    @Operation(summary = "分页查询流程定义列表")
    public HttpResult<PageResult<ProcessDefinitionVO>> queryPage(
            @RequestBody(required = false) ProcessDefinitionQueryDTO query) {
        return HttpResult.back(processDefinitionService.queryPage(query));
    }

    @GetMapping("/deployList")
    @Operation(summary = "查询已发布可发起的流程定义列表")
    public HttpResult<List<ProcessDefinitionVO>> deployList(
            @Parameter(description = "流程分类编码（default / oa，必填）", required = true)
            @RequestParam String processCategory) {
        return HttpResult.back(processDefinitionService.deployList(processCategory));
    }

    @GetMapping("/versions")
    @Operation(summary = "查询流程定义历史发布版本列表")
    public HttpResult<List<ProcessDefinitionVersionVO>> versions(
            @Parameter(description = "流程定义 ID", required = true) @RequestParam Integer id) {
        return HttpResult.back(processDefinitionService.versionList(id));
    }

    @GetMapping("/startInfo")
    @Operation(summary = "获取流程发起页表单、候选审批人与发起抄送配置")
    public HttpResult<ProcessStartInfoVO> startInfo(
            @Parameter(description = "流程定义 ID", required = true) @RequestParam Integer id,
            @Parameter(description = "版本号（可选，留空读当前发布版本）")
            @RequestParam(required = false) String version) {
        return HttpResult.back(processDefinitionService.startInfo(id, version));
    }

    @GetMapping("/startCopyCandidates")
    @Operation(summary = "弹窗懒加载发起阶段/草稿页手动抄送候选人（仅 specified 范围）")
    public HttpResult<List<UserSelectorVO>> startCopyCandidates(
            @Parameter(description = "流程定义 ID", required = true) @RequestParam Integer id,
            @Parameter(description = "版本号（可选，留空读当前发布版本）")
            @RequestParam(required = false) String version) {
        return HttpResult.back(processDefinitionService.startCopyCandidates(id, version));
    }

    @GetMapping("/delegateExpressions")
    @Operation(summary = "查询可选的 ServiceTask 委托表达式列表")
    public HttpResult<List<SelectOption>> delegateExpressions() {
        return HttpResult.back(processDefinitionService.delegateExpressions());
    }

    @PostMapping("/previewCandidatePool")
    @Operation(summary = "画布选人策略组实时预览（纯静态求值，返回命中总数、各组命中数、排除数与前 50 名人员）")
    public HttpResult<CandidatePoolPreviewVO> previewCandidatePool(@Valid @RequestBody CandidatePoolPreviewDTO dto) {
        return HttpResult.back(processDefinitionService.previewCandidatePool(dto));
    }

}
