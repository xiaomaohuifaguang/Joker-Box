package com.cat.simple.log.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.log.model.dto.WebLogQueryDTO;
import com.cat.simple.log.model.vo.WebLogVO;
import com.cat.simple.log.service.WebLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Web 请求审计日志接口（审计日志仅支持查询，不开放人工增改删）
 */
@Tag(name = "审计日志")
@Validated
@RestController
@RequestMapping("/webLog")
@RequiredArgsConstructor
public class WebLogController {

    private final WebLogService webLogService;

    @Operation(summary = "审计日志详情")
    @GetMapping("/info")
    public HttpResult<WebLogVO> info(
            @Parameter(description = "日志 ID", required = true) @RequestParam Integer id) {
        return HttpResult.back(webLogService.info(id));
    }

    @Operation(summary = "分页查询审计日志")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<WebLogVO>> queryPage(@RequestBody(required = false) WebLogQueryDTO query) {
        return HttpResult.back(webLogService.queryPage(query));
    }

}
