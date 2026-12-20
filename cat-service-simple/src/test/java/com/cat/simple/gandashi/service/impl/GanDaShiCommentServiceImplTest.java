package com.cat.simple.gandashi.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.simple.gandashi.mapper.GanDaShiCommentMapper;
import com.cat.simple.gandashi.mapper.GanDaShiPostMapper;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCreateDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentQueryDTO;
import com.cat.simple.gandashi.model.entity.GanDaShiCommentDO;
import com.cat.simple.gandashi.model.entity.GanDaShiCommentDetail;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDO;
import com.cat.simple.gandashi.model.vo.GanDaShiCommentVO;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.model.vo.UserVO;
import com.cat.simple.system.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GanDaShiCommentServiceImpl 评论单元测试")
class GanDaShiCommentServiceImplTest {

    @Mock
    private GanDaShiCommentMapper ganDaShiCommentMapper;
    @Mock
    private GanDaShiPostMapper ganDaShiPostMapper;
    @Mock
    private UserService userService;

    private GanDaShiCommentServiceImpl commentService;

    @BeforeEach
    void setUp() {
        commentService = new GanDaShiCommentServiceImpl(ganDaShiCommentMapper, ganDaShiPostMapper, userService);
        TestSecuritySupport.setCurrentUser(
                TestSecuritySupport.user(7, "alice", "爱丽丝", List.of(2), List.of(), false));
    }

    @AfterEach
    void tearDown() {
        TestSecuritySupport.clear();
    }

    @Test
    @DisplayName("发表一级评论与二级楼中楼回复应正确校验外键、原子累加回复数并回填被回复人昵称")
    void addTopLevelAndNestedReplyShouldWork() {
        assertThatThrownBy(() -> commentService.add(new GanDaShiCommentCreateDTO().setPostId("1").setComment(" ")))
                .isInstanceOf(BaseBusinessException.class);
        assertThatThrownBy(() -> commentService.add(new GanDaShiCommentCreateDTO().setPostId("bad").setComment("hi")))
                .isInstanceOf(BaseBusinessException.class);

        when(ganDaShiPostMapper.selectById(1)).thenReturn(null);
        assertThatThrownBy(() -> commentService.add(new GanDaShiCommentCreateDTO().setPostId("1").setComment("hi")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("所属帖子不存在");

        // 一级评论
        when(ganDaShiPostMapper.selectById(1)).thenReturn(new GanDaShiPostDO().setId(1));
        doAnswer(inv -> {
            GanDaShiCommentDO c = inv.getArgument(0);
            c.setId(10);
            return 1;
        }).when(ganDaShiCommentMapper).insert(any(GanDaShiCommentDO.class));

        GanDaShiCommentVO top = commentService.add(new GanDaShiCommentCreateDTO()
                .setPostId("1")
                .setComment("沙发"));
        assertThat(top.getId()).isEqualTo(10);
        assertThat(top.getCreateByName()).isEqualTo("爱丽丝");
        assertThat(top.getReplayName()).isNull();
        verify(ganDaShiCommentMapper, never()).incrementReplayCount(any());

        // 二级回复（回复楼中楼另一条评论 id=11，作者 id=9）
        when(ganDaShiCommentMapper.selectById(10)).thenReturn(new GanDaShiCommentDO().setId(10).setCreateBy("8"));
        when(ganDaShiCommentMapper.selectById(11)).thenReturn(new GanDaShiCommentDO().setId(11).setCreateBy("9"));
        UserVO targetUser = new UserVO();
        targetUser.setId(9);
        targetUser.setNickname("鲍勃");
        when(userService.getUserInfo(9)).thenReturn(targetUser);

        GanDaShiCommentVO reply = commentService.add(new GanDaShiCommentCreateDTO()
                .setPostId("1")
                .setParentId("10")
                .setReplayId("11")
                .setComment("赞同"));
        assertThat(reply.getReplayName()).isEqualTo("鲍勃");
        verify(ganDaShiCommentMapper).incrementReplayCount(10);
    }

    @Test
    @DisplayName("删除二级回复应同步递减主评论回复数，详情与分页查询应正确处理边界")
    void deleteInfoAndQueryPageShouldWork() {
        assertThatThrownBy(() -> commentService.delete(null)).isInstanceOf(BaseBusinessException.class);
        when(ganDaShiCommentMapper.selectById(99)).thenReturn(null);
        assertThatThrownBy(() -> commentService.delete(99)).isInstanceOf(BaseBusinessException.class);

        // 非本人非管理员删他人评论 -> 403
        when(ganDaShiCommentMapper.selectById(13))
                .thenReturn(new GanDaShiCommentDO().setId(13).setParentId("10").setCreateBy("999").setComment("他人评论"));
        assertThatThrownBy(() -> commentService.delete(13))
                .isInstanceOf(BaseBusinessException.class)
                .extracting(e -> ((BaseBusinessException) e).getCode())
                .isEqualTo(HttpResultStatus.FORBIDDEN.code());
        verify(ganDaShiCommentMapper, never()).deleteById(13);

        // 本人删自己的二级回复 -> 成功并递减主评论回复数
        when(ganDaShiCommentMapper.selectById(12))
                .thenReturn(new GanDaShiCommentDO().setId(12).setParentId("10").setCreateBy("7").setComment("子评"));
        commentService.delete(12);
        verify(ganDaShiCommentMapper).deleteById(12);
        verify(ganDaShiCommentMapper).decrementReplayCount(10);

        // 管理员删他人评论 -> 成功
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.adminUser());
        commentService.delete(13);
        verify(ganDaShiCommentMapper).deleteById(13);
        TestSecuritySupport.setCurrentUser(
                TestSecuritySupport.user(7, "alice", "爱丽丝", List.of(2), List.of(), false));

        assertThatThrownBy(() -> commentService.info(null)).isInstanceOf(BaseBusinessException.class);
        when(ganDaShiCommentMapper.selectById(12)).thenReturn(new GanDaShiCommentDO().setId(12).setComment("子评"));
        assertThat(commentService.info(12).getComment()).isEqualTo("子评");

        // postId 为空直接返回空分页
        PageResult<GanDaShiCommentVO> empty = commentService.queryPage(new GanDaShiCommentQueryDTO());
        assertThat(empty.getTotal()).isZero();
        verify(ganDaShiCommentMapper, never()).selectCommentPage(any(), any());

        GanDaShiCommentDetail detail = new GanDaShiCommentDetail();
        detail.setId(10);
        detail.setComment("沙发");
        detail.setCreateByName("爱丽丝");
        Page<GanDaShiCommentDetail> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(detail));
        when(ganDaShiCommentMapper.selectCommentPage(any(), any())).thenReturn(page);

        PageResult<GanDaShiCommentVO> result = commentService.queryPage(new GanDaShiCommentQueryDTO().setPostId("1"));
        assertThat(result.getRecords()).hasSize(1);
        assertThat(result.getRecords().getFirst().getCreateByName()).isEqualTo("爱丽丝");

        // 评论游标分页：空 postId 返回空结果
        CursorResult<GanDaShiCommentVO> emptyCursor = commentService.cursorPage(new GanDaShiCommentCursorQueryDTO());
        assertThat(emptyCursor.getRecords()).isEmpty();
        assertThat(emptyCursor.isHasMore()).isFalse();
        verify(ganDaShiCommentMapper, never()).selectCommentCursor(any(), any(), any(), anyInt());

        // 评论游标分页：一级主评多查 1 条判 hasMore 并编码 (createTime, id)
        LocalDateTime t1 = LocalDateTime.of(2026, 12, 20, 21, 0, 0);
        GanDaShiCommentDetail c20 = new GanDaShiCommentDetail();
        c20.setId(20);
        c20.setComment("主评20");
        c20.setCreateTime(t1);
        GanDaShiCommentDetail c19 = new GanDaShiCommentDetail();
        c19.setId(19);
        c19.setComment("主评19");
        c19.setCreateTime(t1.minusMinutes(1));
        when(ganDaShiCommentMapper.selectCommentCursor(any(), isNull(), isNull(), eq(2)))
                .thenReturn(List.of(c20, c19));

        GanDaShiCommentCursorQueryDTO firstCursorQuery = new GanDaShiCommentCursorQueryDTO().setPostId("1");
        firstCursorQuery.setSize(1);
        CursorResult<GanDaShiCommentVO> firstCursorRes = commentService.cursorPage(firstCursorQuery);
        assertThat(firstCursorRes.getRecords()).extracting(GanDaShiCommentVO::getId).containsExactly(20);
        assertThat(firstCursorRes.isHasMore()).isTrue();
        assertThat(CursorCodec.decodeTimeAndIntId(firstCursorRes.getNextCursor()).id()).isEqualTo(20);

        // 带游标续翻二级回复并到达末尾
        when(ganDaShiCommentMapper.selectCommentCursor(any(), eq(t1), eq(20), eq(2)))
                .thenReturn(List.of(c19));
        GanDaShiCommentCursorQueryDTO nextCursorQuery = new GanDaShiCommentCursorQueryDTO().setPostId("1").setParentId("10");
        nextCursorQuery.setCursor(firstCursorRes.getNextCursor());
        nextCursorQuery.setSize(1);
        CursorResult<GanDaShiCommentVO> nextCursorRes = commentService.cursorPage(nextCursorQuery);
        assertThat(nextCursorRes.getRecords()).extracting(GanDaShiCommentVO::getId).containsExactly(19);
        assertThat(nextCursorRes.isHasMore()).isFalse();
        assertThat(nextCursorRes.getNextCursor()).isNull();
    }

}
