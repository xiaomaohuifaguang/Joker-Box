package com.cat.simple.gandashi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentQueryDTO;
import com.cat.simple.gandashi.model.entity.GanDaShiCommentDO;
import com.cat.simple.gandashi.model.entity.GanDaShiCommentDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 干大事帖子评论 Mapper（{@code cat_gan_da_shi_comment}）
 */
@Mapper
public interface GanDaShiCommentMapper extends BaseMapper<GanDaShiCommentDO> {

    /**
     * 分页查询未删除评论（一级评论倒序，二级回复正序并关联被回复人昵称）
     */
    IPage<GanDaShiCommentDetail> selectCommentPage(IPage<GanDaShiCommentDetail> page,
                                                   @Param("param") GanDaShiCommentQueryDTO param);

    /**
     * 游标分页查询未删除评论（一级主评倒序 Keyset，二级回复正序 Keyset）
     */
    List<GanDaShiCommentDetail> selectCommentCursor(@Param("param") GanDaShiCommentCursorQueryDTO param,
                                                    @Param("cursorTime") LocalDateTime cursorTime,
                                                    @Param("cursorId") Integer cursorId,
                                                    @Param("limit") int limit);

    /**
     * 原子递增一级主评论回复数
     */
    int incrementReplayCount(@Param("id") Integer id);

    /**
     * 原子递减一级主评论回复数（下限为 0）
     */
    int decrementReplayCount(@Param("id") Integer id);

}
