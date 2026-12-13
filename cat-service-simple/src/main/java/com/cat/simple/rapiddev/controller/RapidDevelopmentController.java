package com.cat.simple.rapiddev.controller;

import com.cat.common.model.response.HttpResult;
import com.cat.simple.rapiddev.model.dto.CodeGenRequestDTO;
import com.cat.simple.rapiddev.model.vo.CodeGenPreviewVO;
import com.cat.simple.rapiddev.model.vo.TableSummaryVO;
import com.cat.simple.rapiddev.service.RapidDevelopmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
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
 * 代码生成器与表结构元数据接口
 */
@Tag(name = "代码生成")
@Validated
@RestController
@RequestMapping("/rapidDevelopment")
@RequiredArgsConstructor
public class RapidDevelopmentController {

    private final RapidDevelopmentService rapidDevelopmentService;

    @Operation(summary = "查询当前数据库全部业务表")
    @GetMapping("/tables")
    public HttpResult<List<TableSummaryVO>> listTables(
            @Parameter(description = "表名或注释模糊搜索关键字")
            @RequestParam(required = false) String search) {
        return HttpResult.back(rapidDevelopmentService.listTables(search));
    }

    @Operation(summary = "生成并预览标准代码清单")
    @PostMapping("/generate")
    public HttpResult<CodeGenPreviewVO> generate(@Valid @RequestBody CodeGenRequestDTO request) {
        return HttpResult.back(rapidDevelopmentService.generate(request));
    }

    @Operation(summary = "打包下载生成的代码 ZIP 压缩包")
    @PostMapping("/downloadZip")
    public void downloadZip(@Valid @RequestBody CodeGenRequestDTO request, HttpServletResponse response) {
        rapidDevelopmentService.downloadZip(request, response);
    }

}
