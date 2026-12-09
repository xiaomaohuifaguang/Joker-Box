package com.cat.simple.mail.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.mail.model.dto.MailInfoQueryDTO;
import com.cat.simple.mail.model.entity.MailInfoDO;
import com.cat.simple.mail.model.vo.MailInfoVO;
import com.cat.simple.support.CatMapperIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MailInfoMapper L2 XML 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("MailInfoMapper XML 联调测试")
class MailInfoMapperIT {

    @Autowired
    private MailInfoMapper mailInfoMapper;

    @Test
    @DisplayName("邮件记录写入与动态条件分页查询 XML 应正常执行并自动回滚")
    void selectMailInfoPageShouldSupportAllDynamicFilters() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        MailInfoDO record = new MailInfoDO();
        record.setToMail("it_" + suffix + "@example.com");
        record.setSubject("IT验证码_" + suffix);
        record.setContent("<p>code</p>");
        record.setVariable("{\"code\":\"123456\"}");
        record.setSendTime(LocalDateTime.now());
        mailInfoMapper.insert(record);

        MailInfoQueryDTO query = new MailInfoQueryDTO();
        query.setToMail(suffix);
        query.setSubject(suffix);
        query.setSearch(suffix);

        IPage<MailInfoVO> page = mailInfoMapper.selectMailInfoPage(new Page<>(1, 5), query);

        assertThat(page.getTotal()).isEqualTo(1L);
        assertThat(page.getRecords()).extracting(MailInfoVO::getId).containsExactly(record.getId());
    }

}
