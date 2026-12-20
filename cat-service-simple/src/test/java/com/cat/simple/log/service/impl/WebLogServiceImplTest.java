package com.cat.simple.log.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.log.mapper.WebLogMapper;
import com.cat.simple.log.model.entity.WebLogDO;
import com.cat.simple.log.model.vo.WebLogVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WebLogServiceImpl L1 纯单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("WebLogServiceImpl 审计日志服务单元测试")
class WebLogServiceImplTest {

    @Mock
    private WebLogMapper webLogMapper;

    @InjectMocks
    private WebLogServiceImpl webLogService;

    @Test
    @DisplayName("保存、详情与分页查询应正确委派 Mapper，不存在时抛出业务异常")
    void saveInfoAndQueryPageShouldWork() {
        WebLogDO entity = new WebLogDO();
        entity.setId(1);
        entity.setReqPath("/user/userInfo");
        entity.setTraceId("trace-svc-001");
        webLogService.save(entity);
        verify(webLogMapper).insert(entity);

        when(webLogMapper.selectById(1)).thenReturn(entity);
        WebLogVO detail = webLogService.info(1);
        assertThat(detail.getReqPath()).isEqualTo("/user/userInfo");
        assertThat(detail.getTraceId()).isEqualTo("trace-svc-001");

        when(webLogMapper.selectById(999)).thenReturn(null);
        assertThatThrownBy(() -> webLogService.info(999))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("日志记录不存在");

        WebLogVO vo = new WebLogVO();
        vo.setId(1);
        Page<WebLogVO> mpPage = new Page<>(1, 10, 1);
        mpPage.setRecords(List.of(vo));
        when(webLogMapper.selectWebLogPage(any(IPage.class), any())).thenReturn(mpPage);
        assertThat(webLogService.queryPage(null).getTotal()).isEqualTo(1L);
    }

}
