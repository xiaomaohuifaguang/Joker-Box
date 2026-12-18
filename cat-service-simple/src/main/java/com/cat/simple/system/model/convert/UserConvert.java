package com.cat.simple.system.model.convert;

import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.model.entity.UserExtendDO;
import com.cat.simple.system.model.vo.UserExtendVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.model.vo.UserVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 用户对象转换器
 */
@Mapper
public interface UserConvert {

    UserConvert INSTANCE = Mappers.getMapper(UserConvert.class);

    @Mapping(target = "userExtend", ignore = true)
    UserVO toVO(UserDO entity);

    UserExtendVO toExtendVO(UserExtendDO entity);

    @Mapping(target = "orgIds", ignore = true)
    @Mapping(target = "orgNames", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    UserSelectorVO toSelectorVO(UserDO entity);

    List<UserSelectorVO> toSelectorVOList(List<UserDO> list);

}
