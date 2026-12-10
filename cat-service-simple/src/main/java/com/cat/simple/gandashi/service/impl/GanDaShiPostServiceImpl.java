package com.cat.simple.gandashi.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.gandashi.constant.GanDaShiConstants;
import com.cat.simple.gandashi.mapper.GanDaShiPostMapper;
import com.cat.simple.gandashi.model.convert.GanDaShiConvert;
import com.cat.simple.gandashi.model.dto.GanDaShiPostCreateDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiPostQueryDTO;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDO;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDetail;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDocument;
import com.cat.simple.gandashi.model.vo.GanDaShiPostVO;
import com.cat.simple.gandashi.mq.GanDaShiVectorProducer;
import com.cat.simple.gandashi.service.GanDaShiPostService;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.SortOrder;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.search.SourceConfig;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 干大事主贴业务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GanDaShiPostServiceImpl implements GanDaShiPostService {

    private final GanDaShiPostMapper ganDaShiPostMapper;
    private final UserService userService;
    private final ObjectProvider<OpenSearchService> openSearchServiceProvider;
    private final GanDaShiVectorProducer ganDaShiVectorProducer;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(GanDaShiPostCreateDTO dto) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        return addWithUser(
                dto,
                String.valueOf(loginUser.getUserId()),
                loginUser.getUsername(),
                loginUser.getNickname()
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer addWithUser(GanDaShiPostCreateDTO dto, String userId, String username, String nickname) {
        if (dto == null || !StringUtils.hasText(dto.getContent())) {
            throw new BaseBusinessException("帖子内容不能为空");
        }
        String title = StringUtils.hasText(dto.getTitle())
                ? dto.getTitle().trim()
                : GanDaShiConstants.DEFAULT_TITLE;
        String digest = buildDigest(dto.getText());

        GanDaShiPostDO entity = new GanDaShiPostDO()
                .setTitle(title)
                .setContent(dto.getContent())
                .setText(dto.getText())
                .setDigest(digest)
                .setDeleted("0")
                .setCreateBy(userId)
                .setCreateTime(LocalDateTime.now())
                .setViewCount(0);
        ganDaShiPostMapper.insert(entity);

        GanDaShiPostDocument doc = GanDaShiConvert.INSTANCE.toPostDocument(entity)
                .setCreateUsername(username)
                .setCreateByName(nickname);

        TransactionUtils.afterCommit(() -> {
            syncIndexSafely(doc);
            ganDaShiVectorProducer.send(doc);
        });
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("帖子 ID 不能为空");
        }
        GanDaShiPostDO existing = ganDaShiPostMapper.selectById(id);
        if (existing == null) {
            throw new BaseBusinessException("帖子不存在");
        }
        requireOwnerOrAdmin(existing.getCreateBy(), "仅作者本人或管理员可删除该帖子");
        ganDaShiPostMapper.deleteById(id);

        TransactionUtils.afterCommit(() -> {
            GanDaShiPostDocument patch = new GanDaShiPostDocument().setDeleted("1");
            syncUpdateSafely(id, patch);
        });
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public GanDaShiPostVO info(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("帖子 ID 不能为空");
        }
        GanDaShiPostDetail detail = ganDaShiPostMapper.selectPostDetailById(id);
        if (detail == null) {
            throw new BaseBusinessException("帖子不存在");
        }
        ganDaShiPostMapper.incrementViewCount(id);
        int nextViewCount = (detail.getViewCount() == null ? 0 : detail.getViewCount()) + 1;
        detail.setViewCount(nextViewCount);

        TransactionUtils.afterCommit(() -> {
            GanDaShiPostDocument patch = new GanDaShiPostDocument().setViewCount(nextViewCount);
            syncUpdateSafely(id, patch);
        });
        return GanDaShiConvert.INSTANCE.toPostVO(detail);
    }

    @Override
    public PageResult<GanDaShiPostVO> queryPage(GanDaShiPostQueryDTO query) {
        GanDaShiPostQueryDTO effective = normalizeQuery(query);

        // 统一先解析 createUsername -> userId，确保 OpenSearch 与 MySQL 分支语义一致
        if (StringUtils.hasText(effective.getCreateUsername())) {
            UserDO user = userService.getByUsername(effective.getCreateUsername().trim());
            if (user == null) {
                return PageResult.of(List.of(), 0L, effective.getCurrent(), effective.getSize());
            }
            effective.setUserId(String.valueOf(user.getId()));
        }

        OpenSearchService openSearchService = openSearchServiceProvider.getIfAvailable();
        boolean exceedWindow = effective.getCurrent() * effective.getSize() > GanDaShiConstants.OPENSEARCH_MAX_RESULT_WINDOW;
        if (openSearchService == null || exceedWindow) {
            return queryPageFromDb(effective);
        }

        try {
            return queryPageFromOpenSearch(openSearchService, effective);
        } catch (Exception ex) {
            log.warn("[GanDaShi] OpenSearch 分页检索失败，降级回查 MySQL: {}", ex.getMessage());
            return queryPageFromDb(effective);
        }
    }

    private PageResult<GanDaShiPostVO> queryPageFromOpenSearch(OpenSearchService openSearchService,
                                                               GanDaShiPostQueryDTO query) {
        Query dsl = Query.of(q -> q.bool(b -> {
            b.filter(f -> f.term(t -> t.field("deleted").value(FieldValue.of("0"))));
            if (StringUtils.hasText(query.getSearch())) {
                b.must(m -> m.multiMatch(mm -> mm
                        .fields("title", "text")
                        .query(query.getSearch().trim())
                ));
            }
            if (StringUtils.hasText(query.getUserId())) {
                b.filter(f -> f.term(t -> t.field("createBy").value(FieldValue.of(query.getUserId().trim()))));
            }
            return b;
        }));

        SourceConfig sourceConfig = SourceConfig.of(src -> src.filter(f -> f
                .includes("*")
                .excludes("textEmbeddings")
        ));
        SortOptions sortByCreateTimeDesc = SortOptions.of(sort -> sort.field(f -> f
                .field("createTime")
                .order(SortOrder.Desc)
        ));

        PageResult<GanDaShiPostDocument> docPage = openSearchService.searchPage(
                GanDaShiConstants.POST_INDEX,
                query,
                dsl,
                sourceConfig,
                GanDaShiPostDocument.class,
                sortByCreateTimeDesc
        );
        List<GanDaShiPostVO> records = docPage.getRecords().stream()
                .map(GanDaShiConvert.INSTANCE::toPostVO)
                .toList();
        return PageResult.of(records, docPage.getTotal(), docPage.getCurrent(), docPage.getSize());
    }

    private PageResult<GanDaShiPostVO> queryPageFromDb(GanDaShiPostQueryDTO query) {
        IPage<GanDaShiPostDetail> page = ganDaShiPostMapper.selectPostPage(PageUtils.toPage(query), query);
        return PageUtils.toPageResult(page, GanDaShiConvert.INSTANCE::toPostVO);
    }

    private void syncIndexSafely(GanDaShiPostDocument doc) {
        OpenSearchService openSearchService = openSearchServiceProvider.getIfAvailable();
        if (openSearchService == null) {
            return;
        }
        try {
            openSearchService.index(GanDaShiConstants.POST_INDEX, String.valueOf(doc.getId()), doc);
        } catch (Exception ex) {
            log.error("[GanDaShi] OpenSearch 写入帖子失败 postId={}", doc.getId(), ex);
        }
    }

    private void syncUpdateSafely(Integer id, GanDaShiPostDocument patch) {
        OpenSearchService openSearchService = openSearchServiceProvider.getIfAvailable();
        if (openSearchService == null) {
            return;
        }
        try {
            openSearchService.update(GanDaShiConstants.POST_INDEX, String.valueOf(id), patch, GanDaShiPostDocument.class);
        } catch (Exception ex) {
            log.error("[GanDaShi] OpenSearch 局部更新帖子失败 postId={}", id, ex);
        }
    }

    private static void requireOwnerOrAdmin(String ownerUserId, String deniedMessage) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        boolean isOwner = String.valueOf(loginUser.getUserId()).equals(ownerUserId);
        if (!loginUser.isAdmin() && !isOwner) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, deniedMessage);
        }
    }

    private static GanDaShiPostQueryDTO normalizeQuery(GanDaShiPostQueryDTO query) {
        GanDaShiPostQueryDTO copy = new GanDaShiPostQueryDTO();
        if (query != null) {
            copy.setCurrent(query.getCurrent());
            copy.setSize(query.getSize());
            copy.setSearch(query.getSearch());
            copy.setCreateUsername(query.getCreateUsername());
            copy.setUserId(query.getUserId());
        }
        return copy;
    }

    private static String buildDigest(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        return text.substring(0, Math.min(text.length(), GanDaShiConstants.DIGEST_MAX_LENGTH));
    }

}
