package com.cat.simple.mail.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.mail.mapper.MailInfoMapper;
import com.cat.simple.mail.model.entity.MailInfoDO;
import com.cat.simple.mail.model.vo.MailInfoVO;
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
 * MailInfoServiceImpl L1 纯单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MailInfoServiceImpl 邮件记录服务单元测试")
class MailInfoServiceImplTest {

    @Mock
    private MailInfoMapper mailInfoMapper;

    @InjectMocks
    private MailInfoServiceImpl mailInfoService;

    @Test
    @DisplayName("保存、详情与分页查询应正确委派 Mapper，不存在时抛出业务异常")
    void saveInfoAndQueryPageShouldWork() {
        MailInfoDO entity = new MailInfoDO();
        entity.setId(1);
        entity.setToMail("alice@example.com");
        mailInfoService.save(entity);
        verify(mailInfoMapper).insert(entity);

        when(mailInfoMapper.selectById(1)).thenReturn(entity);
        assertThat(mailInfoService.info(1).getToMail()).isEqualTo("alice@example.com");

        when(mailInfoMapper.selectById(999)).thenReturn(null);
        assertThatThrownBy(() -> mailInfoService.info(999))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("邮件记录不存在");

        MailInfoVO vo = new MailInfoVO();
        vo.setId(1);
        Page<MailInfoVO> mpPage = new Page<>(1, 10, 1);
        mpPage.setRecords(List.of(vo));
        when(mailInfoMapper.selectMailInfoPage(any(IPage.class), any())).thenReturn(mpPage);
        assertThat(mailInfoService.queryPage(null).getTotal()).isEqualTo(1L);
    }

}
