package com.cat.simple.mail.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.mail.model.dto.MailInfoQueryDTO;
import com.cat.simple.mail.model.entity.MailInfoDO;
import com.cat.simple.mail.model.vo.MailInfoVO;
import org.apache.ibatis.annotations.Param;

/**
 * 邮件记录 Mapper 接口
 */
public interface MailInfoMapper extends BaseMapper<MailInfoDO> {

    IPage<MailInfoVO> selectMailInfoPage(IPage<?> page, @Param("query") MailInfoQueryDTO query);

}
