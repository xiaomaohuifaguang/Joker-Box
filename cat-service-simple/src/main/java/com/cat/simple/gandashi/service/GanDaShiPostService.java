package com.cat.simple.gandashi.service;

import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageResult;
import com.cat.simple.gandashi.model.dto.GanDaShiPostCreateDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiPostCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiPostQueryDTO;
import com.cat.simple.gandashi.model.vo.GanDaShiPostVO;

/**
 * 干大事主贴业务接口
 */
public interface GanDaShiPostService {

    /**
     * 当前登录用户发布新帖（写库后在事务提交后同步 OpenSearch 并投递向量化 MQ）
     */
    Integer add(GanDaShiPostCreateDTO dto);

    /**
     * 以指定作者身份发布新帖（供定时任务/爬虫等内部场景复用）
     */
    Integer addWithUser(GanDaShiPostCreateDTO dto, String userId, String username, String nickname);

    /**
     * 逻辑删除主贴（事务提交后同步更新 OpenSearch 删除标记）
     */
    void delete(Integer id);

    /**
     * 查询主贴详情并原子递增浏览量（事务提交后同步更新 OpenSearch 浏览量）
     */
    GanDaShiPostVO info(Integer id);

    /**
     * 分页检索主贴（10000 条内优先走 OpenSearch 全文检索，深度分页或中间件不可用时自动降级回查 MySQL）
     */
    PageResult<GanDaShiPostVO> queryPage(GanDaShiPostQueryDTO query);

    /**
     * 游标分页检索主贴（基于 OpenSearch 原生 {@code search_after} 突破 10000 条深分页窗口，不可用时自动平滑降级 MySQL Keyset 游标）
     */
    CursorResult<GanDaShiPostVO> cursorPage(GanDaShiPostCursorQueryDTO query);

}
