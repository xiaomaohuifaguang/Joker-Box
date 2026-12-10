package com.cat.common.mybatis;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.config.MybatisPlusAutoConfiguration;
import com.cat.common.mybatis.handler.CatMetaObjectHandler;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import lombok.Data;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * cat-common-mybatis-plus 自动配置、字段填充、分页桥接与事务回调 L1 单元测试
 */
@DisplayName("cat-common-mybatis-plus 单元测试")
class MybatisPlusCommonTest {

    @AfterEach
    void clearTxSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("TransactionUtils 在无事务时应立即执行，在活跃事务中应延迟至提交/完成后触发")
    void transactionUtilsShouldDeferWhenSynchronizationActive() {
        AtomicInteger counter = new AtomicInteger();

        // null 安全短路
        TransactionUtils.afterCommit(null);
        TransactionUtils.afterCompletion(null);
        assertThat(counter.get()).isZero();

        // 无事务：立即执行
        TransactionUtils.afterCommit(counter::incrementAndGet);
        TransactionUtils.afterCompletion(counter::incrementAndGet);
        assertThat(counter.get()).isEqualTo(2);

        // 活跃事务：注册回调，提交/完成前不执行
        TransactionSynchronizationManager.initSynchronization();
        TransactionUtils.afterCommit(counter::incrementAndGet);
        TransactionUtils.afterCompletion(counter::incrementAndGet);
        assertThat(counter.get()).isEqualTo(2);

        List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
        assertThat(syncs).hasSize(2);
        syncs.forEach(TransactionSynchronization::afterCommit);
        assertThat(counter.get()).isEqualTo(3);
        syncs.forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
        assertThat(counter.get()).isEqualTo(4);
    }

    @Test
    @DisplayName("CatMetaObjectHandler 应自动填充 createTime/updateTime/deleted，并在更新时强制刷新已有 updateTime")
    void metaObjectHandlerShouldFillInsertAndOverwriteUpdateTime() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), DummyEntity.class);
        CatMetaObjectHandler handler = new CatMetaObjectHandler();
        DummyEntity entity = new DummyEntity();
        MetaObject meta = SystemMetaObject.forObject(entity);

        handler.insertFill(meta);
        assertThat(entity.getCreateTime()).isNotNull();
        assertThat(entity.getUpdateTime()).isNotNull();
        assertThat(entity.getDeleted()).isEqualTo("0");

        LocalDateTime oldTime = LocalDateTime.of(2020, 1, 1, 0, 0, 0);
        entity.setUpdateTime(oldTime);
        handler.updateFill(meta);
        assertThat(entity.getUpdateTime()).isAfter(oldTime);
    }

    @Test
    @DisplayName("PageUtils 应完成 PageQuery/Page/PageResult 的双向安全转换")
    void pageUtilsShouldConvertPaginationObjects() {
        Page<String> defaultPage = PageUtils.toPage(null);
        assertThat(defaultPage.getCurrent()).isEqualTo(PageQuery.DEFAULT_CURRENT);
        assertThat(defaultPage.getSize()).isEqualTo(PageQuery.DEFAULT_SIZE);

        PageQuery query = new PageQuery();
        query.setCurrent(3);
        query.setSize(20);
        Page<Integer> mpPage = PageUtils.toPage(query);
        mpPage.setTotal(45L);
        mpPage.setRecords(List.of(10, 20));

        PageResult<Integer> raw = PageUtils.toPageResult(mpPage);
        assertThat(raw.getTotal()).isEqualTo(45L);
        assertThat(raw.getRecords()).containsExactly(10, 20);

        PageResult<String> mapped = PageUtils.toPageResult(mpPage, i -> "v-" + i);
        assertThat(mapped.getRecords()).containsExactly("v-10", "v-20");
    }

    @Test
    @DisplayName("MybatisPlusAutoConfiguration 应装配分页/防全表拦截器与字段填充器")
    void autoConfigurationShouldRegisterInterceptorAndMetaHandler() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(MybatisPlusAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(MybatisPlusInterceptor.class);
                    assertThat(context).hasSingleBean(MetaObjectHandler.class);
                    assertThat(context.getBean(MybatisPlusInterceptor.class).getInterceptors()).hasSize(2);
                });
    }

    @Data
    static class DummyEntity {
        @TableField(fill = FieldFill.INSERT)
        private LocalDateTime createTime;
        @TableField(fill = FieldFill.INSERT_UPDATE)
        private LocalDateTime updateTime;
        @TableField(fill = FieldFill.INSERT)
        private String deleted;
    }

}
