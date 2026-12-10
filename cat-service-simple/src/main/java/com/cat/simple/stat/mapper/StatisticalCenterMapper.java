package com.cat.simple.stat.mapper;

import com.cat.simple.stat.model.entity.StatBucket;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 统计中心只读聚合 Mapper（跨 {@code cat_user} / {@code cat_api_path} / {@code cat_web_log} 统计）
 */
@Mapper
public interface StatisticalCenterMapper {

    /**
     * 统计未删除用户总数
     */
    long countActiveUsers();

    /**
     * 统计指定时间点（含）之后注册的未删除用户数
     */
    long countActiveUsersSince(@Param("startTime") LocalDateTime startTime);

    /**
     * 按天聚合指定时间点（含）之后的每日用户注册量
     */
    List<StatBucket> registerCountByDate(@Param("startTime") LocalDateTime startTime);

    /**
     * 统计请求次数排名前 N 的接口调用总量
     */
    List<StatBucket> apiReqTotal(@Param("limit") int limit);

}
