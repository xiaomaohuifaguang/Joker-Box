package com.cat.simple.gandashi.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiPostCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiPostQueryDTO;
import com.cat.simple.gandashi.model.entity.GanDaShiCommentDO;
import com.cat.simple.gandashi.model.entity.GanDaShiCommentDetail;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDO;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDetail;
import com.cat.simple.support.CatMapperIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 干大事主贴与评论 Mapper XML L2 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("干大事 Mapper XML 联调测试")
class GanDaShiMapperIT {

    @Autowired
    private GanDaShiPostMapper ganDaShiPostMapper;
    @Autowired
    private GanDaShiCommentMapper ganDaShiCommentMapper;

    @Test
    @DisplayName("主贴分页/详情/浏览计数与评论逻辑删除过滤、回复计数 XML 应与真实库表兼容")
    void postAndCommentXmlQueriesShouldExecuteCleanly() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        LocalDateTime now = LocalDateTime.now().withNano(0);

        GanDaShiPostDO post = new GanDaShiPostDO()
                .setTitle("IT干大事_" + suffix)
                .setContent("<p>正文_" + suffix + "</p>")
                .setText("正文_" + suffix)
                .setDigest("正文_" + suffix)
                .setDeleted("0")
                .setCreateBy("1")
                .setCreateTime(now)
                .setViewCount(0);
        ganDaShiPostMapper.insert(post);
        assertThat(post.getId()).isNotNull();

        GanDaShiPostQueryDTO postQuery = new GanDaShiPostQueryDTO();
        postQuery.setSearch(suffix);
        IPage<GanDaShiPostDetail> postPage = ganDaShiPostMapper.selectPostPage(new Page<>(1, 5), postQuery);
        assertThat(postPage.getTotal()).isEqualTo(1L);

        GanDaShiPostCursorQueryDTO postCursorQuery = new GanDaShiPostCursorQueryDTO();
        postCursorQuery.setSearch(suffix);
        List<GanDaShiPostDetail> postCursorFirst = ganDaShiPostMapper.selectPostCursor(postCursorQuery, null, null, 5);
        assertThat(postCursorFirst).hasSize(1);
        List<GanDaShiPostDetail> postCursorNext = ganDaShiPostMapper.selectPostCursor(postCursorQuery, now, post.getId(), 5);
        assertThat(postCursorNext).isEmpty();

        assertThat(ganDaShiPostMapper.incrementViewCount(post.getId())).isEqualTo(1);
        GanDaShiPostDetail detail = ganDaShiPostMapper.selectPostDetailById(post.getId());
        assertThat(detail).isNotNull();
        assertThat(detail.getViewCount()).isEqualTo(1);

        // 一级评论 + 二级回复 + 逻辑删除过滤验证
        GanDaShiCommentDO parent = new GanDaShiCommentDO()
                .setPostId(String.valueOf(post.getId()))
                .setComment("主评论_" + suffix)
                .setDeleted("0")
                .setCreateBy("1")
                .setCreateTime(now)
                .setReplayCount(0);
        ganDaShiCommentMapper.insert(parent);

        assertThat(ganDaShiCommentMapper.incrementReplayCount(parent.getId())).isEqualTo(1);
        GanDaShiCommentDO child = new GanDaShiCommentDO()
                .setPostId(String.valueOf(post.getId()))
                .setParentId(String.valueOf(parent.getId()))
                .setReplayId(String.valueOf(parent.getId()))
                .setComment("子回复_" + suffix)
                .setDeleted("0")
                .setCreateBy("1")
                .setCreateTime(now.plusSeconds(1))
                .setReplayCount(0);
        ganDaShiCommentMapper.insert(child);

        GanDaShiCommentQueryDTO topQuery = new GanDaShiCommentQueryDTO().setPostId(String.valueOf(post.getId()));
        IPage<GanDaShiCommentDetail> topPage = ganDaShiCommentMapper.selectCommentPage(new Page<>(1, 5), topQuery);
        assertThat(topPage.getTotal()).isEqualTo(1L);
        assertThat(topPage.getRecords().getFirst().getReplayCount()).isEqualTo(1);

        GanDaShiCommentQueryDTO childQuery = new GanDaShiCommentQueryDTO()
                .setPostId(String.valueOf(post.getId()))
                .setParentId(String.valueOf(parent.getId()));
        IPage<GanDaShiCommentDetail> childPage = ganDaShiCommentMapper.selectCommentPage(new Page<>(1, 5), childQuery);
        assertThat(childPage.getTotal()).isEqualTo(1L);

        GanDaShiCommentCursorQueryDTO topCursorQuery = new GanDaShiCommentCursorQueryDTO()
                .setPostId(String.valueOf(post.getId()));
        assertThat(ganDaShiCommentMapper.selectCommentCursor(topCursorQuery, null, null, 5)).hasSize(1);
        assertThat(ganDaShiCommentMapper.selectCommentCursor(topCursorQuery, now, parent.getId(), 5)).isEmpty();

        GanDaShiCommentCursorQueryDTO childCursorQuery = new GanDaShiCommentCursorQueryDTO()
                .setPostId(String.valueOf(post.getId()))
                .setParentId(String.valueOf(parent.getId()));
        assertThat(ganDaShiCommentMapper.selectCommentCursor(childCursorQuery, null, null, 5)).hasSize(1);
        assertThat(ganDaShiCommentMapper.selectCommentCursor(childCursorQuery, child.getCreateTime(), child.getId(), 5)).isEmpty();

        ganDaShiCommentMapper.deleteById(child.getId());
        assertThat(ganDaShiCommentMapper.decrementReplayCount(parent.getId())).isEqualTo(1);
        assertThat(ganDaShiCommentMapper.selectCommentPage(new Page<>(1, 5), childQuery).getTotal()).isZero();
    }

}
