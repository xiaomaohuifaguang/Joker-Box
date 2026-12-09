package com.cat.simple.mail.model.convert;

import com.cat.simple.mail.model.entity.MailInfoDO;
import com.cat.simple.mail.model.vo.MailInfoVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 邮件记录对象转换器
 */
@Mapper
public interface MailInfoConvert {

    MailInfoConvert INSTANCE = Mappers.getMapper(MailInfoConvert.class);

    MailInfoVO toVO(MailInfoDO entity);

}
