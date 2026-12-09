package com.cat.simple.mail.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.mail.model.dto.MailInfoQueryDTO;
import com.cat.simple.mail.model.entity.MailInfoDO;
import com.cat.simple.mail.model.vo.MailInfoVO;

/**
 * 邮件记录服务接口
 */
public interface MailInfoService {

    /**
     * 保存邮件发送记录
     */
    void save(MailInfoDO entity);

    /**
     * 查询邮件记录详情（含 HTML 正文与模板变量）
     */
    MailInfoVO info(Integer id);

    /**
     * 分页查询邮件记录（不含大字段正文）
     */
    PageResult<MailInfoVO> queryPage(MailInfoQueryDTO query);

}
