package com.cat.common.model;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorQuery;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * cat-common-core 核心模型与异常 L1 单元测试
 */
@DisplayName("cat-common-core 核心模型与异常单元测试")
class CoreModelAndExceptionTest {

    @Test
    @DisplayName("HttpResult 各工厂方法与 isSuccess 语义应正确，且计算方法标注 @JsonIgnore 与 @Schema(hidden=true)")
    void httpResultFactoriesAndAnnotationsShouldBeConsistent() throws Exception {
        HttpResult<Void> ok = HttpResult.back();
        assertThat(ok.isSuccess()).isTrue();
        assertThat(ok.getCode()).isEqualTo(HttpResultStatus.SUCCESS.code());

        HttpResult<String> withData = HttpResult.back("hello");
        assertThat(withData.getData()).isEqualTo("hello");

        HttpResult<Void> err = HttpResult.back(HttpResultStatus.FORBIDDEN, null, "禁止访问");
        assertThat(err.isSuccess()).isFalse();
        assertThat(err.getCode()).isEqualTo(403L);
        assertThat(err.getMsg()).isEqualTo("禁止访问");

        var isSuccessMethod = HttpResult.class.getMethod("isSuccess");
        assertThat(isSuccessMethod.isAnnotationPresent(JsonIgnore.class)).isTrue();
        assertThat(isSuccessMethod.getAnnotation(Schema.class).hidden()).isTrue();
    }

    @Test
    @DisplayName("PageQuery 应限制安全页码与页大小上限，PageResult 应正确计算总页数并支持 map 转换")
    void pageQueryAndPageResultShouldEnforceBoundsAndMapCorrectly() throws Exception {
        PageQuery invalid = new PageQuery();
        invalid.setCurrent(0);
        invalid.setSize(999);
        assertThat(invalid.getSafeCurrent()).isEqualTo(PageQuery.DEFAULT_CURRENT);
        assertThat(invalid.getSafeSize()).isEqualTo(PageQuery.MAX_SIZE);

        PageQuery nonPositiveSize = new PageQuery();
        nonPositiveSize.setSize(-5);
        assertThat(nonPositiveSize.getSafeSize()).isEqualTo(PageQuery.DEFAULT_SIZE);

        PageResult<Integer> page = PageResult.of(List.of(1, 2, 3), 25L, 2L, 10L);
        assertThat(page.getPages()).isEqualTo(3L);
        PageResult<String> mapped = page.map(String::valueOf);
        assertThat(mapped.getRecords()).containsExactly("1", "2", "3");
        assertThat(mapped.getTotal()).isEqualTo(25L);

        assertThat(PageResult.empty((PageQuery) null).getSize()).isEqualTo(PageQuery.DEFAULT_SIZE);
        assertThat(PageResult.empty(invalid).getSize()).isEqualTo(PageQuery.MAX_SIZE);
        assertThat(new PageResult<String>(null, 0L, 1L, 0L).getPages()).isEqualTo(0L);

        // 验证 PageQuery 辅助方法同样标注 @JsonIgnore 与 @Schema(hidden = true)
        for (String methodName : List.of("getSafeCurrent", "getSafeSize")) {
            var m = PageQuery.class.getMethod(methodName);
            assertThat(m.isAnnotationPresent(JsonIgnore.class)).isTrue();
            assertThat(m.getAnnotation(Schema.class).hidden()).isTrue();
        }
    }

    @Test
    @DisplayName("BaseBusinessException 各构造器应正确保留状态码、消息与根因")
    void baseBusinessExceptionConstructorsShouldPreserveFields() {
        IllegalStateException cause = new IllegalStateException("root");
        BaseBusinessException e1 = new BaseBusinessException("业务错误");
        BaseBusinessException e2 = new BaseBusinessException("带根因", cause);
        BaseBusinessException e3 = new BaseBusinessException(400L, "自定义码");
        BaseBusinessException e4 = new BaseBusinessException(HttpResultStatus.UNAUTHORIZED);
        BaseBusinessException e5 = new BaseBusinessException(HttpResultStatus.NOT_FOUND, "记录不存在");

        assertThat(e1.getCode()).isEqualTo(HttpResultStatus.ERROR.code());
        assertThat(e2.getCause()).isSameAs(cause);
        assertThat(e3.getCode()).isEqualTo(400L);
        assertThat(e4.getCode()).isEqualTo(401L);
        assertThat(e5.getCode()).isEqualTo(404L);
        assertThat(e5.getMessage()).isEqualTo("记录不存在");
    }

    @Test
    @DisplayName("CursorQuery、CursorResult 与 CursorCodec 应正确限幅、转换、编解码并拦截非法游标")
    void cursorModelsAndCodecShouldWorkEndToEnd() throws Exception {
        CursorQuery invalid = new CursorQuery().setSize(999).setCursor("   ");
        assertThat(invalid.getSafeSize()).isEqualTo(CursorQuery.MAX_SIZE);
        assertThat(invalid.hasCursor()).isFalse();

        CursorQuery nonPositive = new CursorQuery().setSize(0).setCursor("abc");
        assertThat(nonPositive.getSafeSize()).isEqualTo(CursorQuery.DEFAULT_SIZE);
        assertThat(nonPositive.hasCursor()).isTrue();

        for (String methodName : List.of("getSafeSize", "hasCursor")) {
            var m = CursorQuery.class.getMethod(methodName);
            assertThat(m.isAnnotationPresent(JsonIgnore.class)).isTrue();
            assertThat(m.getAnnotation(Schema.class).hidden()).isTrue();
        }

        CursorResult<Integer> cursorResult = CursorResult.of(List.of(10, 20), true, "tok-1", 20);
        CursorResult<String> mapped = cursorResult.map(String::valueOf);
        assertThat(mapped.getRecords()).containsExactly("10", "20");
        assertThat(mapped.isHasMore()).isTrue();
        assertThat(mapped.getNextCursor()).isEqualTo("tok-1");

        // hasMore=false 时强制清空 nextCursor，避免前端误续翻
        CursorResult<String> noMore = CursorResult.of(List.of("a"), false, "ignored", 10);
        assertThat(noMore.getNextCursor()).isNull();
        assertThat(CursorResult.empty((CursorQuery) null).getSize()).isEqualTo(CursorQuery.DEFAULT_SIZE);
        assertThat(CursorResult.empty(invalid).getSize()).isEqualTo(CursorQuery.MAX_SIZE);

        // CursorCodec 多类型无损往返（含特殊字符与 null）
        List<Object> mixed = new ArrayList<>();
        mixed.add(1766166680000L);
        mixed.add(1.25d);
        mixed.add(Boolean.TRUE);
        mixed.add("a:b;c 中文");
        mixed.add(null);
        String encoded = CursorCodec.encodeValues(mixed);
        assertThat(CursorCodec.decodeValues(encoded)).containsExactly(1766166680000L, 1.25d, true, "a:b;c 中文", null);

        // 单主键与 (LocalDateTime, id) 复合游标往返
        String idToken = CursorCodec.encodeId(42);
        assertThat(CursorCodec.decodeIntId(idToken)).isEqualTo(42);

        LocalDateTime ts = LocalDateTime.of(2026, 12, 20, 21, 30, 0);
        String timeIdToken = CursorCodec.encodeTimeAndId(ts, 88);
        CursorCodec.TimeIdCursor decoded = CursorCodec.decodeTimeAndIntId(timeIdToken);
        assertThat(decoded.time()).isEqualTo(ts);
        assertThat(decoded.id()).isEqualTo(88);

        // 非法或被篡改游标统一抛出 400 业务异常
        assertThatThrownBy(() -> CursorCodec.decodeValues("not-valid-base64!!!"))
                .isInstanceOf(BaseBusinessException.class)
                .extracting(e -> ((BaseBusinessException) e).getCode())
                .isEqualTo(HttpResultStatus.BAD_REQUEST.code());
        assertThatThrownBy(() -> CursorCodec.decodeIntId(timeIdToken))
                .isInstanceOf(BaseBusinessException.class)
                .extracting(e -> ((BaseBusinessException) e).getCode())
                .isEqualTo(HttpResultStatus.BAD_REQUEST.code());
    }

}
