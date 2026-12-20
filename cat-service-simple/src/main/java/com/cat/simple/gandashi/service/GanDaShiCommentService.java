package com.cat.simple.gandashi.service;

import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageResult;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCreateDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentQueryDTO;
import com.cat.simple.gandashi.model.vo.GanDaShiCommentVO;

/**
 * 干大事帖子评论业务接口
 */
public interface GanDaShiCommentService {

    /**
     * 新增评论或二级回复（自动校验所属帖子/父评论并原子更新主评论回复数）
     */
    GanDaShiCommentVO add(GanDaShiCommentCreateDTO dto);

    /**
     * 逻辑删除评论（若为二级回复则同步原子递减所属主评论回复数）
     */
    void delete(Integer id);

    /**
     * 查询单条评论详情
     */
    GanDaShiCommentVO info(Integer id);

    /**
     * 分页查询帖子评论（{@code parentId} 为空查一级主评并按时间倒序，非空查该主评下二级回复并按时间正序）
     */
    PageResult<GanDaShiCommentVO> queryPage(GanDaShiCommentQueryDTO query);

    /**
     * 游标分页查询帖子评论（{@code parentId} 为空按时间倒序游标，非空按时间正序游标展开二级回复）
     */
    CursorResult<GanDaShiCommentVO> cursorPage(GanDaShiCommentCursorQueryDTO query);

}
