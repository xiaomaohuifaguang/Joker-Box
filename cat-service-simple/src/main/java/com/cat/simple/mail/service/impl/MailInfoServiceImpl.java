package com.cat.simple.mail.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.simple.mail.mapper.MailInfoMapper;
import com.cat.simple.mail.model.convert.MailInfoConvert;
import com.cat.simple.mail.model.dto.MailInfoQueryDTO;
import com.cat.simple.mail.model.entity.MailInfoDO;
import com.cat.simple.mail.model.vo.MailInfoVO;
import com.cat.simple.mail.service.MailInfoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 邮件记录服务实现
 */
@Service
@RequiredArgsConstructor
public class MailInfoServiceImpl implements MailInfoService {

    private final MailInfoMapper mailInfoMapper;

    @Override
    public void save(MailInfoDO entity) {
        mailInfoMapper.insert(entity);
    }

    @Override
    public MailInfoVO info(Integer id) {
        MailInfoDO entity = mailInfoMapper.selectById(id);
        if (entity == null) {
            throw new BaseBusinessException("邮件记录不存在");
        }
        return MailInfoConvert.INSTANCE.toVO(entity);
    }

    @Override
    public PageResult<MailInfoVO> queryPage(MailInfoQueryDTO query) {
        MailInfoQueryDTO param = query == null ? new MailInfoQueryDTO() : query;
        IPage<MailInfoVO> mpPage = mailInfoMapper.selectMailInfoPage(PageUtils.toPage(param), param);
        return PageUtils.toPageResult(mpPage);
    }

}
