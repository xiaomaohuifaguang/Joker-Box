package com.cat.simple.log.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.log.model.dto.WebLogQueryDTO;
import com.cat.simple.log.model.entity.WebLogDO;
import com.cat.simple.log.model.vo.WebLogVO;

/**
 * Web 请求审计日志服务接口
 */
public interface WebLogService {

    /**
     * 落库一条审计日志（供切面异步调用）
     */
    void save(WebLogDO entity);

    /**
     * 查询单条审计日志详情
     */
    WebLogVO info(Integer id);

    /**
     * 分页查询审计日志
     */
    PageResult<WebLogVO> queryPage(WebLogQueryDTO query);

}
