package com.cat.simple.stat.controller;

import com.cat.common.model.response.HttpResult;
import com.cat.simple.stat.model.vo.ChartDataVO;
import com.cat.simple.stat.model.vo.PeopleCountVO;
import com.cat.simple.stat.service.StatisticalCenterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 统计中心数据看板接口
 */
@Tag(name = "统计中心")
@Validated
@RestController
@RequestMapping("/statisticalCenter")
@RequiredArgsConstructor
public class StatisticalCenterController {

    private final StatisticalCenterService statisticalCenterService;

    @Operation(summary = "用户总数与今日新增统计")
    @GetMapping("/peopleCount")
    public HttpResult<PeopleCountVO> peopleCount() {
        return HttpResult.back(statisticalCenterService.peopleCount());
    }

    @Operation(summary = "近 N 天每日新增用户折线图（默认近 7 天）")
    @GetMapping("/peopleCreateByDay")
    public HttpResult<ChartDataVO> peopleCreateByDay(
            @Parameter(description = "统计天数（1~90，默认 7）")
            @Min(value = 1, message = "统计天数不能小于 1")
            @Max(value = 90, message = "统计天数不能大于 90")
            @RequestParam(defaultValue = "7") Integer days) {
        return HttpResult.back(statisticalCenterService.peopleCreateByDay(days));
    }

    @Operation(summary = "接口请求次数 Top N 统计（默认前 10）")
    @GetMapping("/apiReqTotal")
    public HttpResult<ChartDataVO> apiReqTotal(
            @Parameter(description = "返回条数上限（1~50，默认 10）")
            @Min(value = 1, message = "条数不能小于 1")
            @Max(value = 50, message = "条数不能大于 50")
            @RequestParam(defaultValue = "10") Integer limit) {
        return HttpResult.back(statisticalCenterService.apiReqTotal(limit));
    }

}
