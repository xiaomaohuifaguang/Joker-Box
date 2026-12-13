package com.cat.simple.process.model.convert;

import com.cat.simple.process.model.entity.ProcessDefinitionBytearrayDO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.entity.ProcessGatewayConditionDO;
import com.cat.simple.process.model.entity.ProcessHandleInfoDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.entity.ProcessInstanceRow;
import com.cat.simple.process.model.entity.ProcessNodeFieldPermissionDO;
import com.cat.simple.process.model.vo.ProcessDefinitionDetailVO;
import com.cat.simple.process.model.vo.ProcessDefinitionFormVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVersionVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionVO;
import com.cat.simple.process.model.vo.ProcessHandleInfoVO;
import com.cat.simple.process.model.vo.ProcessInstanceDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;
import com.cat.simple.process.model.vo.ProcessNodeFieldPermissionVO;
import com.cat.simple.process.model.vo.ProcessStartInfoVO;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 流程管理域 DO 与 VO 转换器
 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface ProcessConvert {

    ProcessConvert INSTANCE = Mappers.getMapper(ProcessConvert.class);

    ProcessDefinitionVO toDefinitionVO(ProcessDefinitionDO entity);

    ProcessDefinitionDetailVO toDefinitionDetailVO(ProcessDefinitionDO entity);

    ProcessStartInfoVO toStartInfoVO(ProcessDefinitionDO entity);

    List<ProcessDefinitionVO> toDefinitionVOList(List<ProcessDefinitionDO> entities);

    ProcessDefinitionVersionVO toVersionVO(ProcessDefinitionBytearrayDO entity);

    List<ProcessDefinitionVersionVO> toVersionVOList(List<ProcessDefinitionBytearrayDO> entities);

    ProcessDefinitionFormVO toFormBindingVO(ProcessDefinitionFormDO entity);

    List<ProcessDefinitionFormVO> toFormBindingVOList(List<ProcessDefinitionFormDO> entities);

    ProcessNodeFieldPermissionVO toFieldPermissionVO(ProcessNodeFieldPermissionDO entity);

    List<ProcessNodeFieldPermissionVO> toFieldPermissionVOList(List<ProcessNodeFieldPermissionDO> entities);

    ProcessGatewayConditionVO toGatewayConditionVO(ProcessGatewayConditionDO entity);

    ProcessInstanceVO toInstanceVO(ProcessInstanceDO entity);

    ProcessInstanceVO toInstanceVO(ProcessInstanceRow row);

    ProcessInstanceDetailVO toInstanceDetailVO(ProcessInstanceRow row);

    List<ProcessInstanceVO> toInstanceVOList(List<ProcessInstanceRow> rows);

    ProcessHandleInfoVO toHandleInfoVO(ProcessHandleInfoDO entity);

    List<ProcessHandleInfoVO> toHandleInfoVOList(List<ProcessHandleInfoDO> entities);

}
