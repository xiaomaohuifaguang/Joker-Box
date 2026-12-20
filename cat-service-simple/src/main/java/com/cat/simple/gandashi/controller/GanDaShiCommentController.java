package com.cat.simple.gandashi.controller;

import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCreateDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentQueryDTO;
import com.cat.simple.gandashi.model.vo.GanDaShiCommentVO;
import com.cat.simple.gandashi.service.GanDaShiCommentService;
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
 * 干大事论坛评论接口
 */
@Tag(name = "干大事论坛评论")
@Validated
@RestController
@RequestMapping("/ganDaShiComment")
@RequiredArgsConstructor
public class GanDaShiCommentController {

    private final GanDaShiCommentService ganDaShiCommentService;

    @Operation(summary = "发表评论或二级回复")
    @PostMapping("/add")
    public HttpResult<GanDaShiCommentVO> add(@Valid @RequestBody GanDaShiCommentCreateDTO dto) {
        return HttpResult.back(ganDaShiCommentService.add(dto));
    }

    @Operation(summary = "删除评论")
    @PostMapping("/remove")
    public HttpResult<Void> remove(
            @Parameter(description = "评论 ID", required = true) @NotNull(message = "评论 ID 不能为空") @RequestParam Integer id) {
        ganDaShiCommentService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "评论详情")
    @GetMapping("/info")
    public HttpResult<GanDaShiCommentVO> info(
            @Parameter(description = "评论 ID", required = true) @NotNull(message = "评论 ID 不能为空") @RequestParam Integer id) {
        return HttpResult.back(ganDaShiCommentService.info(id));
    }

    @Operation(summary = "分页查询帖子评论")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<GanDaShiCommentVO>> queryPage(@RequestBody(required = false) GanDaShiCommentQueryDTO query) {
        return HttpResult.back(ganDaShiCommentService.queryPage(query));
    }

    @Operation(summary = "游标分页查询帖子评论（主评倒序游标，二级回复正序游标）")
    @PostMapping("/cursorPage")
    public HttpResult<CursorResult<GanDaShiCommentVO>> cursorPage(
            @RequestBody(required = false) GanDaShiCommentCursorQueryDTO query) {
        return HttpResult.back(ganDaShiCommentService.cursorPage(query));
    }

}
