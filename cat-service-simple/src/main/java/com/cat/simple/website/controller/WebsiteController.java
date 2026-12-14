package com.cat.simple.website.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.website.model.dto.WebsiteCreateDTO;
import com.cat.simple.website.model.dto.WebsiteQueryDTO;
import com.cat.simple.website.model.dto.WebsiteUpdateDTO;
import com.cat.simple.website.model.vo.WebsiteGroupVO;
import com.cat.simple.website.model.vo.WebsiteVO;
import com.cat.simple.website.service.WebsiteService;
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

import java.util.List;

/**
 * 网站收藏管理接口
 */
@Tag(name = "网站收藏")
@Validated
@RestController
@RequestMapping("/website")
@RequiredArgsConstructor
public class WebsiteController {

    private final WebsiteService websiteService;

    @Operation(summary = "分页查询网站收藏")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<WebsiteVO>> queryPage(@RequestBody(required = false) WebsiteQueryDTO query) {
        return HttpResult.back(websiteService.queryPage(query));
    }

    @Operation(summary = "分组查询网站收藏")
    @GetMapping("/group")
    public HttpResult<List<WebsiteGroupVO>> group() {
        return HttpResult.back(websiteService.groups());
    }

    @Operation(summary = "新增网站收藏")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody WebsiteCreateDTO dto) {
        return HttpResult.back(websiteService.add(dto));
    }

    @Operation(summary = "修改网站收藏")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody WebsiteUpdateDTO dto) {
        websiteService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "删除网站收藏")
    @PostMapping("/delete")
    public HttpResult<Void> delete(
            @Parameter(description = "网站收藏 ID", required = true) @NotNull(message = "网站收藏 ID 不能为空") @RequestParam Integer id) {
        websiteService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "网站收藏详情")
    @GetMapping("/info")
    public HttpResult<WebsiteVO> info(
            @Parameter(description = "网站收藏 ID", required = true) @NotNull(message = "网站收藏 ID 不能为空") @RequestParam Integer id) {
        return HttpResult.back(websiteService.info(id));
    }

}
