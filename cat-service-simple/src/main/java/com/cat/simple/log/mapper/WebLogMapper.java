package com.cat.simple.log.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.log.model.dto.WebLogQueryDTO;
import com.cat.simple.log.model.entity.WebLogDO;
import com.cat.simple.log.model.vo.WebLogVO;
import org.apache.ibatis.annotations.Param;

/**
 * Web 请求审计日志 Mapper 接口
 */
public interface WebLogMapper extends BaseMapper<WebLogDO> {

    IPage<WebLogVO> selectWebLogPage(IPage<?> page, @Param("query") WebLogQueryDTO query);

    /**
     * 归档指定时间之前的审计日志至 cat_web_log_bak（由 WebLogBakTask 定时调用）
     */
    int archiveBefore(@Param("endDate") String endDate);

}
