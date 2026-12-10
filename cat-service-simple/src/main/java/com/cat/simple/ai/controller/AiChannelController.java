package com.cat.simple.ai.controller;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.model.dto.AiChannelCreateDTO;
import com.cat.simple.ai.model.dto.AiChannelProbeDTO;
import com.cat.simple.ai.model.dto.AiChannelUpdateDTO;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiRemoteModelVO;
import com.cat.simple.ai.service.AiChannelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * AI 模型渠道管理接口
 */
@Tag(name = "AI 模型渠道管理")
@Validated
@RestController
@RequestMapping("/ai/channel")
@RequiredArgsConstructor
public class AiChannelController {

    private final AiChannelService aiChannelService;

    @Operation(summary = "新增渠道")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody AiChannelCreateDTO dto) {
        return HttpResult.back(aiChannelService.add(dto));
    }

    @Operation(summary = "删除渠道")
    @PostMapping("/remove")
    public HttpResult<Void> remove(@Parameter(description = "渠道 ID", required = true) @RequestParam Integer id) {
        aiChannelService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "修改渠道")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody AiChannelUpdateDTO dto) {
        aiChannelService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "渠道详情")
    @GetMapping("/info")
    public HttpResult<AiChannelVO> info(@Parameter(description = "渠道 ID", required = true) @RequestParam Integer id) {
        return HttpResult.back(aiChannelService.info(id));
    }

    @Operation(summary = "分页查询渠道")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<AiChannelVO>> queryPage(@RequestBody(required = false) PageQuery query) {
        return HttpResult.back(aiChannelService.queryPage(query));
    }

    @Operation(summary = "测试渠道连通性")
    @PostMapping("/test")
    public HttpResult<Boolean> test(@RequestBody AiChannelProbeDTO dto) {
        return HttpResult.back(aiChannelService.test(dto));
    }

    @Operation(summary = "拉取远端渠道模型列表")
    @PostMapping("/models")
    public HttpResult<List<AiRemoteModelVO>> models(@RequestBody AiChannelProbeDTO dto) {
        return HttpResult.back(aiChannelService.fetchRemoteModels(dto));
    }

    @Operation(summary = "按模型类型分组查询渠道及模型")
    @GetMapping("/listByType")
    public HttpResult<List<AiChannelVO>> listByType(
            @Parameter(description = "模型类型（CHAT / EMBEDDING）", required = true) @NotBlank(message = "模型类型不能为空") @RequestParam String type) {
        ModelType modelType = ModelType.of(type);
        if (modelType == null) {
            throw new BaseBusinessException("模型类型错误");
        }
        return HttpResult.back(aiChannelService.listByType(modelType));
    }

}
