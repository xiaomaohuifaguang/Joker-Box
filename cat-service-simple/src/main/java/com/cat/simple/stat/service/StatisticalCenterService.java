package com.cat.simple.stat.service;

import com.cat.simple.stat.model.vo.ChartDataVO;
import com.cat.simple.stat.model.vo.PeopleCountVO;

/**
 * 统计中心业务接口
 */
public interface StatisticalCenterService {

    /**
     * 查询用户总数与今日新增注册数
     */
    PeopleCountVO peopleCount();

    /**
     * 查询近 N 天每日新增注册用户趋势（缺失日期自动补 0，默认 7 天）
     */
    ChartDataVO peopleCreateByDay(int days);

    /**
     * 查询调用量排名前 N 的接口请求统计（默认前 10）
     */
    ChartDataVO apiReqTotal(int limit);

}
