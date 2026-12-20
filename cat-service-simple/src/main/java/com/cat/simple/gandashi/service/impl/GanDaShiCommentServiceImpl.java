package com.cat.simple.gandashi.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.gandashi.mapper.GanDaShiCommentMapper;
import com.cat.simple.gandashi.mapper.GanDaShiPostMapper;
import com.cat.simple.gandashi.model.convert.GanDaShiConvert;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCreateDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiCommentQueryDTO;
import com.cat.simple.gandashi.model.entity.GanDaShiCommentDO;
import com.cat.simple.gandashi.model.entity.GanDaShiCommentDetail;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDO;
import com.cat.simple.gandashi.model.vo.GanDaShiCommentVO;
import com.cat.simple.gandashi.service.GanDaShiCommentService;
import com.cat.simple.system.model.vo.UserVO;
import com.cat.simple.system.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 干大事帖子评论业务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GanDaShiCommentServiceImpl implements GanDaShiCommentService {

    private final GanDaShiCommentMapper ganDaShiCommentMapper;
    private final GanDaShiPostMapper ganDaShiPostMapper;
    private final UserService userService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public GanDaShiCommentVO add(GanDaShiCommentCreateDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getComment())) {
            throw new BaseBusinessException("评论内容不能为空");
        }
        Integer postIdInt = parseIntegerId(dto.getPostId(), "帖子 ID");
        GanDaShiPostDO post = ganDaShiPostMapper.selectById(postIdInt);
        if (post == null) {
            throw new BaseBusinessException("所属帖子不存在");
        }

        GanDaShiCommentDO replayComment = null;
        String replayId = StringUtils.hasText(dto.getReplayId()) ? dto.getReplayId().trim() : null;
        if (replayId != null) {
            replayComment = ganDaShiCommentMapper.selectById(parseIntegerId(replayId, "被回复评论 ID"));
            if (replayComment == null) {
                throw new BaseBusinessException("被回复评论不存在");
            }
        }

        String parentId = StringUtils.hasText(dto.getParentId()) ? dto.getParentId().trim() : null;
        if (parentId != null) {
            Integer parentIdInt = parseIntegerId(parentId, "主评论 ID");
            GanDaShiCommentDO parentComment = ganDaShiCommentMapper.selectById(parentIdInt);
            if (parentComment == null) {
                throw new BaseBusinessException("主评论不存在");
            }
            ganDaShiCommentMapper.incrementReplayCount(parentIdInt);
        }

        LoginUser loginUser = SecurityUtils.getLoginUser();
        GanDaShiCommentDO entity = new GanDaShiCommentDO()
                .setPostId(String.valueOf(postIdInt))
                .setParentId(parentId)
                .setReplayId(replayId)
                .setComment(dto.getComment())
                .setDeleted("0")
                .setCreateBy(String.valueOf(loginUser.getUserId()))
                .setCreateTime(LocalDateTime.now())
                .setReplayCount(0);
        ganDaShiCommentMapper.insert(entity);

        GanDaShiCommentVO vo = GanDaShiConvert.INSTANCE.toCommentVO(entity)
                .setCreateByName(loginUser.getNickname());
        if (parentId != null && replayId != null && !parentId.equals(replayId) && replayComment != null) {
            vo.setReplayName(resolveUserNicknameSafely(replayComment.getCreateBy()));
        }
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("评论 ID 不能为空");
        }
        GanDaShiCommentDO existing = ganDaShiCommentMapper.selectById(id);
        if (existing == null) {
            throw new BaseBusinessException("评论不存在");
        }
        requireOwnerOrAdmin(existing.getCreateBy(), "仅评论本人或管理员可删除该评论");
        ganDaShiCommentMapper.deleteById(id);

        if (StringUtils.hasText(existing.getParentId())) {
            Integer parentIdInt = tryParseIntegerId(existing.getParentId());
            if (parentIdInt != null) {
                ganDaShiCommentMapper.decrementReplayCount(parentIdInt);
            }
        }
    }

    @Override
    public GanDaShiCommentVO info(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("评论 ID 不能为空");
        }
        GanDaShiCommentDO existing = ganDaShiCommentMapper.selectById(id);
        if (existing == null) {
            throw new BaseBusinessException("评论不存在");
        }
        return GanDaShiConvert.INSTANCE.toCommentVO(existing);
    }

    @Override
    public PageResult<GanDaShiCommentVO> queryPage(GanDaShiCommentQueryDTO query) {
        GanDaShiCommentQueryDTO effective = query == null ? new GanDaShiCommentQueryDTO() : query;
        if (!StringUtils.hasText(effective.getPostId())) {
            return PageResult.of(List.of(), 0L, effective.getCurrent(), effective.getSize());
        }
        IPage<GanDaShiCommentDetail> page = ganDaShiCommentMapper.selectCommentPage(PageUtils.toPage(effective), effective);
        return PageUtils.toPageResult(page, GanDaShiConvert.INSTANCE::toCommentVO);
    }

    @Override
    public CursorResult<GanDaShiCommentVO> cursorPage(GanDaShiCommentCursorQueryDTO query) {
        GanDaShiCommentCursorQueryDTO effective = query == null ? new GanDaShiCommentCursorQueryDTO() : query;
        int size = effective.getSafeSize();
        if (!StringUtils.hasText(effective.getPostId())) {
            return CursorResult.empty(size);
        }
        CursorCodec.TimeIdCursor decodedCursor = effective.hasCursor()
                ? CursorCodec.decodeTimeAndIntId(effective.getCursor())
                : null;
        LocalDateTime cursorTime = decodedCursor == null ? null : decodedCursor.time();
        Integer cursorId = decodedCursor == null ? null : decodedCursor.id();
        List<GanDaShiCommentDetail> fetched = ganDaShiCommentMapper.selectCommentCursor(
                effective, cursorTime, cursorId, size + 1);
        if (fetched == null || fetched.isEmpty()) {
            return CursorResult.empty(size);
        }
        boolean hasMore = fetched.size() > size;
        List<GanDaShiCommentDetail> kept = hasMore ? fetched.subList(0, size) : fetched;
        List<GanDaShiCommentVO> records = kept.stream().map(GanDaShiConvert.INSTANCE::toCommentVO).toList();
        String nextCursor = hasMore
                ? CursorCodec.encodeTimeAndId(kept.getLast().getCreateTime(), kept.getLast().getId())
                : null;
        return CursorResult.of(records, hasMore, nextCursor, size);
    }

    private String resolveUserNicknameSafely(String userIdStr) {
        Integer userId = tryParseIntegerId(userIdStr);
        if (userId == null) {
            return null;
        }
        try {
            UserVO user = userService.getUserInfo(userId);
            return user == null ? null : user.getNickname();
        } catch (Exception ex) {
            log.debug("[GanDaShi] 回填被回复人昵称失败 userId={}: {}", userIdStr, ex.getMessage());
            return null;
        }
    }

    private static void requireOwnerOrAdmin(String ownerUserId, String deniedMessage) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        boolean isOwner = String.valueOf(loginUser.getUserId()).equals(ownerUserId);
        if (!loginUser.isAdmin() && !isOwner) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, deniedMessage);
        }
    }

    private static Integer parseIntegerId(String raw, String fieldLabel) {
        if (!StringUtils.hasText(raw)) {
            throw new BaseBusinessException(fieldLabel + "不能为空");
        }
        Integer parsed = tryParseIntegerId(raw);
        if (parsed == null) {
            throw new BaseBusinessException(fieldLabel + "格式非法");
        }
        return parsed;
    }

    private static Integer tryParseIntegerId(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

}
