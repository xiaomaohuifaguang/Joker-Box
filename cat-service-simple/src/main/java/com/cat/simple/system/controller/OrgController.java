package com.cat.simple.system.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.system.model.dto.OrgCreateDTO;
import com.cat.simple.system.model.dto.OrgQueryDTO;
import com.cat.simple.system.model.dto.OrgUpdateDTO;
import com.cat.simple.system.model.vo.OrgDisplayVO;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.service.OrgService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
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
 * 组织机构管理接口
 */
@Tag(name = "机构管理")
@Validated
@RestController
@RequestMapping("/org")
@RequiredArgsConstructor
public class OrgController {

    private final OrgService orgService;

    @Operation(summary = "新增机构")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody OrgCreateDTO dto) {
        return HttpResult.back(orgService.add(dto));
    }

    @Operation(summary = "删除机构")
    @PostMapping("/remove")
    public HttpResult<Void> remove(@Parameter(description = "组织 ID", required = true) @RequestParam Integer id) {
        orgService.remove(id);
        return HttpResult.back();
    }

    @Operation(summary = "修改机构")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody OrgUpdateDTO dto) {
        orgService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "机构详情")
    @GetMapping("/info")
    public HttpResult<OrgVO> info(@Parameter(description = "组织 ID", required = true) @RequestParam Integer id) {
        return HttpResult.back(orgService.info(id));
    }

    @Operation(summary = "分页查询机构")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<OrgVO>> queryPage(@RequestBody(required = false) OrgQueryDTO query) {
        return HttpResult.back(orgService.queryPage(query));
    }

    @Operation(summary = "查询组织机构树")
    @GetMapping("/getOrgTree")
    public HttpResult<OrgTreeVO> getOrgTree() {
        return HttpResult.back(orgService.getOrgTree());
    }

    @Operation(summary = "组织机构选择器按 ID 批量回显")
    @PostMapping("/selectorInitByIds")
    public HttpResult<List<OrgDisplayVO>> selectorInitByIds(@RequestBody(required = false) List<Integer> ids) {
        return HttpResult.back(orgService.selectorInitByIds(ids));
    }

}
