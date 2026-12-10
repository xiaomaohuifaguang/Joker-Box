package com.cat.simple.gandashi.model.convert;

import com.cat.simple.gandashi.model.entity.GanDaShiCommentDO;
import com.cat.simple.gandashi.model.entity.GanDaShiCommentDetail;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDO;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDetail;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDocument;
import com.cat.simple.gandashi.model.vo.GanDaShiCommentVO;
import com.cat.simple.gandashi.model.vo.GanDaShiPostVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 干大事论坛模型转换器
 */
@Mapper
public interface GanDaShiConvert {

    GanDaShiConvert INSTANCE = Mappers.getMapper(GanDaShiConvert.class);

    GanDaShiPostVO toPostVO(GanDaShiPostDetail detail);

    GanDaShiPostVO toPostVO(GanDaShiPostDocument document);

    @Mapping(target = "createUsername", ignore = true)
    @Mapping(target = "createByName", ignore = true)
    @Mapping(target = "textEmbeddings", ignore = true)
    GanDaShiPostDocument toPostDocument(GanDaShiPostDO entity);

    GanDaShiCommentVO toCommentVO(GanDaShiCommentDetail detail);

    @Mapping(target = "replayName", ignore = true)
    @Mapping(target = "createByName", ignore = true)
    GanDaShiCommentVO toCommentVO(GanDaShiCommentDO entity);

}
