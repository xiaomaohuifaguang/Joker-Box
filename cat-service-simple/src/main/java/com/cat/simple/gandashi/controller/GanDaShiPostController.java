package com.cat.simple.gandashi.controller;

import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.gandashi.model.dto.GanDaShiPostCreateDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiPostCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiPostQueryDTO;
import com.cat.simple.gandashi.model.vo.GanDaShiPostVO;
import com.cat.simple.gandashi.service.GanDaShiPostService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 干大事论坛主贴接口
 */
@Tag(name = "干大事论坛")
@Validated
@RestController
@RequestMapping("/ganDaShiPost")
@RequiredArgsConstructor
public class GanDaShiPostController {

    private final GanDaShiPostService ganDaShiPostService;

    @Operation(summary = "发布新帖")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody GanDaShiPostCreateDTO dto) {
        return HttpResult.back(ganDaShiPostService.add(dto));
    }

    @Operation(summary = "删除帖子")
    @PostMapping("/remove")
    public HttpResult<Void> remove(
            @Parameter(description = "帖子 ID", required = true) @NotNull(message = "帖子 ID 不能为空") @RequestParam Integer id) {
        ganDaShiPostService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "帖子详情")
    @GetMapping("/info")
    public HttpResult<GanDaShiPostVO> info(
            @Parameter(description = "帖子 ID", required = true) @NotNull(message = "帖子 ID 不能为空") @RequestParam Integer id) {
        return HttpResult.back(ganDaShiPostService.info(id));
    }

    @Operation(summary = "分页检索帖子")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<GanDaShiPostVO>> queryPage(@RequestBody(required = false) GanDaShiPostQueryDTO query) {
        return HttpResult.back(ganDaShiPostService.queryPage(query));
    }

    @Operation(summary = "游标分页检索帖子（支持 OpenSearch 无限深分页与 MySQL 自动降级）")
    @PostMapping("/cursorPage")
    public HttpResult<CursorResult<GanDaShiPostVO>> cursorPage(
            @RequestBody(required = false) GanDaShiPostCursorQueryDTO query) {
        return HttpResult.back(ganDaShiPostService.cursorPage(query));
    }

}
