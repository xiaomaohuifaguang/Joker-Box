package ${domainFullPackage}.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import ${domainFullPackage}.mapper.${entityName}Mapper;
import ${domainFullPackage}.model.convert.${entityName}Convert;
import ${domainFullPackage}.model.dto.${entityName}CreateDTO;
import ${domainFullPackage}.model.dto.${entityName}QueryDTO;
import ${domainFullPackage}.model.dto.${entityName}UpdateDTO;
import ${domainFullPackage}.model.entity.${entityName}DO;
import ${domainFullPackage}.model.vo.${entityName}VO;
import ${domainFullPackage}.service.${entityName}Service;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
<#assign needStringUtils = (primaryKey.javaType == "String")>
<#list updateFields as f>
<#if f.sensitive && f.javaType == "String"><#assign needStringUtils = true></#if>
</#list>
<#if needStringUtils>
import org.springframework.util.StringUtils;
</#if>

/**
 * ${tableComment}业务实现
 */
@Service
@RequiredArgsConstructor
public class ${entityName}ServiceImpl implements ${entityName}Service {

    private final ${entityName}Mapper ${entityVarName}Mapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ${primaryKey.javaType} add(${entityName}CreateDTO dto) {
        ${entityName}DO entity = ${entityName}Convert.INSTANCE.toDO(dto);
        ${entityVarName}Mapper.insert(entity);
        return entity.get${primaryKey.fieldNameCap}();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(${primaryKey.javaType} ${primaryKey.fieldName}) {
        requireExisting(${primaryKey.fieldName});
        ${entityVarName}Mapper.deleteById(${primaryKey.fieldName});
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(${entityName}UpdateDTO dto) {
        ${entityName}DO existing = requireExisting(dto.get${primaryKey.fieldNameCap}());
<#list updateFields as field>
<#if field.sensitive && field.javaType == "String">
        if (StringUtils.hasText(dto.get${field.fieldNameCap}())) {
            existing.set${field.fieldNameCap}(dto.get${field.fieldNameCap}());
        }
<#elseif field.sensitive>
        if (dto.get${field.fieldNameCap}() != null) {
            existing.set${field.fieldNameCap}(dto.get${field.fieldNameCap}());
        }
<#else>
        existing.set${field.fieldNameCap}(dto.get${field.fieldNameCap}());
</#if>
</#list>
        ${entityVarName}Mapper.updateById(existing);
    }

    @Override
    public ${entityName}VO info(${primaryKey.javaType} ${primaryKey.fieldName}) {
        return ${entityName}Convert.INSTANCE.toVO(requireExisting(${primaryKey.fieldName}));
    }

    @Override
    public PageResult<${entityName}VO> queryPage(${entityName}QueryDTO query) {
        IPage<${entityName}DO> page = ${entityVarName}Mapper.select${entityName}Page(PageUtils.toPage(query), query);
        return PageUtils.toPageResult(page, ${entityName}Convert.INSTANCE::toVO);
    }

    private ${entityName}DO requireExisting(${primaryKey.javaType} ${primaryKey.fieldName}) {
<#if primaryKey.javaType == "String">
        if (!StringUtils.hasText(${primaryKey.fieldName})) {
<#else>
        if (${primaryKey.fieldName} == null) {
</#if>
            throw new BaseBusinessException("${primaryKey.comment}不能为空");
        }
        ${entityName}DO existing = ${entityVarName}Mapper.selectById(${primaryKey.fieldName});
        if (existing == null) {
            throw new BaseBusinessException("${tableComment}不存在");
        }
        return existing;
    }

}
