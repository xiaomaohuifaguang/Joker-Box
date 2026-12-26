package com.cat.simple.gandashi.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorResult;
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
import com.cat.simple.gandashi.model.dto.GanDaShiPostCursorQueryDTO;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 干大事主贴业务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GanDaShiPostServiceImpl implements GanDaShiPostService {

    private static final int MAX_SEARCH_TERMS = 5;
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");
    private static final Pattern SCRIPT_OR_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)\\b[^>]*>.*?</\\1>");
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");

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
        String plainText = StringUtils.hasText(dto.getText())
                ? dto.getText()
                : extractPlainText(dto.getContent());
        String digest = buildDigest(plainText);

        GanDaShiPostDO entity = new GanDaShiPostDO()
                .setTitle(title)
                .setContent(dto.getContent())
                .setText(plainText)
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

    @Override
    public CursorResult<GanDaShiPostVO> cursorPage(GanDaShiPostCursorQueryDTO query) {
        GanDaShiPostCursorQueryDTO effective = normalizeCursorQuery(query);

        if (StringUtils.hasText(effective.getCreateUsername())) {
            UserDO user = userService.getByUsername(effective.getCreateUsername().trim());
            if (user == null) {
                return CursorResult.empty(effective);
            }
            effective.setUserId(String.valueOf(user.getId()));
        }

        // 先校验并解码复合游标，确保非法游标立即返回 400 而非误触发降级，同时供 OpenSearch 故障时平滑切至 MySQL 续接
        CursorCodec.TimeIdCursor decodedCursor = effective.hasCursor()
                ? CursorCodec.decodeTimeAndIntId(effective.getCursor())
                : null;

        OpenSearchService openSearchService = openSearchServiceProvider.getIfAvailable();
        if (openSearchService == null) {
            return cursorPageFromDb(effective, decodedCursor);
        }

        try {
            return cursorPageFromOpenSearch(openSearchService, effective);
        } catch (BaseBusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("[GanDaShi] OpenSearch 游标检索失败，降级回查 MySQL Keyset: {}", ex.getMessage());
            return cursorPageFromDb(effective, decodedCursor);
        }
    }

    private PageResult<GanDaShiPostVO> queryPageFromOpenSearch(OpenSearchService openSearchService,
                                                               GanDaShiPostQueryDTO query) {
        Query dsl = buildPostSearchDsl(query.getSearch(), query.getUserId());
        SourceConfig sourceConfig = buildPostSourceConfig();

        PageResult<GanDaShiPostDocument> docPage = openSearchService.searchPage(
                GanDaShiConstants.POST_INDEX,
                query,
                dsl,
                sourceConfig,
                GanDaShiPostDocument.class,
                buildPostSortOptions()
        );
        return docPage.map(GanDaShiConvert.INSTANCE::toPostVO);
    }

    private CursorResult<GanDaShiPostVO> cursorPageFromOpenSearch(OpenSearchService openSearchService,
                                                                  GanDaShiPostCursorQueryDTO query) {
        Query dsl = buildPostSearchDsl(query.getSearch(), query.getUserId());
        SourceConfig sourceConfig = buildPostSourceConfig();

        CursorResult<GanDaShiPostDocument> docCursor = openSearchService.searchCursor(
                GanDaShiConstants.POST_INDEX,
                query,
                dsl,
                sourceConfig,
                GanDaShiPostDocument.class,
                buildPostSortOptions()
        );
        return docCursor.map(GanDaShiConvert.INSTANCE::toPostVO);
    }

    private CursorResult<GanDaShiPostVO> cursorPageFromDb(GanDaShiPostCursorQueryDTO query,
                                                          CursorCodec.TimeIdCursor decodedCursor) {
        int size = query.getSafeSize();
        LocalDateTime cursorTime = decodedCursor == null ? null : decodedCursor.time();
        Integer cursorId = decodedCursor == null ? null : decodedCursor.id();
        List<GanDaShiPostDetail> fetched = ganDaShiPostMapper.selectPostCursor(query, cursorTime, cursorId, size + 1);
        if (fetched == null || fetched.isEmpty()) {
            return CursorResult.empty(size);
        }
        boolean hasMore = fetched.size() > size;
        List<GanDaShiPostDetail> kept = hasMore ? fetched.subList(0, size) : fetched;
        List<GanDaShiPostVO> records = kept.stream().map(GanDaShiConvert.INSTANCE::toPostVO).toList();
        String nextCursor = hasMore
                ? CursorCodec.encodeTimeAndId(kept.getLast().getCreateTime(), kept.getLast().getId())
                : null;
        return CursorResult.of(records, hasMore, nextCursor, size);
    }

    static Query buildPostSearchDsl(String search, String userId) {
        return Query.of(q -> q.bool(b -> {
            b.filter(f -> f.term(t -> t.field("deleted").value(FieldValue.of("0"))));
            if (StringUtils.hasText(search)) {
                // 固定按 (createTime DESC, id DESC) 排序，全量走 bool.filter 跳过 BM25 打分并命中 Filter Cache
                for (String term : splitSearchTerms(search)) {
                    b.filter(f -> f.bool(tb -> {
                        tb.minimumShouldMatch("1");
                        tb.should(s -> s.multiMatch(mm -> mm
                                .fields("title", "text")
                                .query(term)
                        ));
                        tb.should(s -> s.matchPhrase(mp -> mp
                                .field("title.ngram")
                                .query(term)
                        ));
                        if (term.codePointCount(0, term.length()) >= 2) {
                            tb.should(s -> s.matchPhrase(mp -> mp
                                    .field("text.ngram")
                                    .query(term)
                            ));
                        }
                        return tb;
                    }));
                }
            }
            if (StringUtils.hasText(userId)) {
                b.filter(f -> f.term(t -> t.field("createBy").value(FieldValue.of(userId.trim()))));
            }
            return b;
        }));
    }

    private static List<String> splitSearchTerms(String search) {
        String trimmed = search.trim();
        String[] parts = WHITESPACE_PATTERN.split(trimmed);
        Set<String> unique = new LinkedHashSet<>();
        for (String part : parts) {
            if (StringUtils.hasText(part)) {
                unique.add(part);
            }
        }
        if (unique.size() > MAX_SEARCH_TERMS) {
            return List.of(trimmed);
        }
        return List.copyOf(unique);
    }

    private static SourceConfig buildPostSourceConfig() {
        return SourceConfig.of(src -> src.filter(f -> f
                .includes("*")
                .excludes("textEmbeddings", "content", "text")
        ));
    }

    private static SortOptions[] buildPostSortOptions() {
        SortOptions sortByCreateTimeDesc = SortOptions.of(sort -> sort.field(f -> f
                .field("createTime")
                .order(SortOrder.Desc)
        ));
        SortOptions sortByIdDesc = SortOptions.of(sort -> sort.field(f -> f
                .field("id")
                .order(SortOrder.Desc)
        ));
        return new SortOptions[]{sortByCreateTimeDesc, sortByIdDesc};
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

    private static GanDaShiPostCursorQueryDTO normalizeCursorQuery(GanDaShiPostCursorQueryDTO query) {
        GanDaShiPostCursorQueryDTO copy = new GanDaShiPostCursorQueryDTO();
        if (query != null) {
            copy.setCursor(query.getCursor());
            copy.setSize(query.getSize());
            copy.setSearch(query.getSearch());
            copy.setCreateUsername(query.getCreateUsername());
            copy.setUserId(query.getUserId());
        }
        return copy;
    }

    static String extractPlainText(String content) {
        if (!StringUtils.hasText(content)) {
            return null;
        }
        String withoutScripts = SCRIPT_OR_STYLE_PATTERN.matcher(content).replaceAll(" ");
        String stripped = HTML_TAG_PATTERN.matcher(withoutScripts).replaceAll(" ");
        // &amp; 必须最后解码，避免 &amp;lt; 被二次反转义成 <
        String unescaped = stripped
                .replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
        String normalized = WHITESPACE_PATTERN.matcher(unescaped).replaceAll(" ").trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private static String buildDigest(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        return text.substring(0, Math.min(text.length(), GanDaShiConstants.DIGEST_MAX_LENGTH));
    }

}
