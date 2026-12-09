package com.cat.simple.mail.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.mail.model.dto.MailInfoQueryDTO;
import com.cat.simple.mail.model.vo.MailInfoVO;
import com.cat.simple.mail.service.MailInfoService;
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
 * 邮件发送记录接口
 */
@Tag(name = "邮件记录")
@Validated
@RestController
@RequestMapping("/mailInfo")
@RequiredArgsConstructor
public class MailInfoController {

    private final MailInfoService mailInfoService;

    @Operation(summary = "邮件记录详情")
    @GetMapping("/info")
    public HttpResult<MailInfoVO> info(
            @Parameter(description = "邮件记录 ID", required = true) @RequestParam Integer id) {
        return HttpResult.back(mailInfoService.info(id));
    }

    @Operation(summary = "分页查询邮件记录")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<MailInfoVO>> queryPage(@RequestBody(required = false) MailInfoQueryDTO query) {
        return HttpResult.back(mailInfoService.queryPage(query));
    }

}
