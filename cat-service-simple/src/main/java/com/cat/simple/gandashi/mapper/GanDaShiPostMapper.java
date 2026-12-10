package com.cat.simple.gandashi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.gandashi.model.dto.GanDaShiPostQueryDTO;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDO;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 干大事主贴 Mapper（{@code cat_gan_da_shi_post}）
 */
@Mapper
public interface GanDaShiPostMapper extends BaseMapper<GanDaShiPostDO> {

    /**
     * 分页查询未删除主贴列表（关联创建人用户名与昵称）
     */
    IPage<GanDaShiPostDetail> selectPostPage(IPage<GanDaShiPostDetail> page,
                                             @Param("param") GanDaShiPostQueryDTO param);

    /**
     * 查询单条未删除主贴详情（关联创建人用户名与昵称）
     */
    GanDaShiPostDetail selectPostDetailById(@Param("id") Integer id);

    /**
     * 原子递增主贴浏览量（避免并发读改写丢失计数）
     */
    int incrementViewCount(@Param("id") Integer id);

}
