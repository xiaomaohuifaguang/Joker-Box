package com.cat.simple.file.model.convert;

import com.cat.simple.file.model.entity.FileInfoDO;
import com.cat.simple.file.model.vo.FileInfoVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 文件信息对象转换器
 */
@Mapper
public interface FileInfoConvert {

    FileInfoConvert INSTANCE = Mappers.getMapper(FileInfoConvert.class);

    FileInfoVO toVO(FileInfoDO entity);

    List<FileInfoVO> toVOList(List<FileInfoDO> entities);

}
