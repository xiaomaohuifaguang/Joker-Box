package ${domainFullPackage}.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import ${domainFullPackage}.mapper.${entityName}Mapper;
import ${domainFullPackage}.model.dto.${entityName}CreateDTO;
import ${domainFullPackage}.model.dto.${entityName}QueryDTO;
import ${domainFullPackage}.model.dto.${entityName}UpdateDTO;
import ${domainFullPackage}.model.entity.${entityName}DO;
import ${domainFullPackage}.model.vo.${entityName}VO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("${entityName}ServiceImpl 单元测试")
class ${entityName}ServiceImplTest {

    @Mock
    private ${entityName}Mapper ${entityVarName}Mapper;

    @InjectMocks
    private ${entityName}ServiceImpl ${entityVarName}Service;

    @Test
    @DisplayName("增删改查与分页主流程及不存在异常应符合预期")
    void crudAndPageShouldWork() {
<#assign sampleId = "1">
<#if primaryKey.javaType == "Long"><#assign sampleId = "1L"><#elseif primaryKey.javaType == "String"><#assign sampleId = '"id-1"'></#if>
        doAnswer(inv -> {
            ${entityName}DO entity = inv.getArgument(0);
            entity.set${primaryKey.fieldNameCap}(${sampleId});
            return 1;
        }).when(${entityVarName}Mapper).insert(any(${entityName}DO.class));

        ${primaryKey.javaType} createdId = ${entityVarName}Service.add(new ${entityName}CreateDTO());
        assertThat(createdId).isEqualTo(${sampleId});

        ${entityName}DO existing = new ${entityName}DO().set${primaryKey.fieldNameCap}(${sampleId});
        when(${entityVarName}Mapper.selectById(${sampleId})).thenReturn(existing);
        assertThat(${entityVarName}Service.info(${sampleId}).get${primaryKey.fieldNameCap}()).isEqualTo(${sampleId});

        ${entityVarName}Service.update(new ${entityName}UpdateDTO().set${primaryKey.fieldNameCap}(${sampleId}));
        verify(${entityVarName}Mapper).updateById(existing);

        ${entityVarName}Service.delete(${sampleId});
        verify(${entityVarName}Mapper).deleteById(${sampleId});

        when(${entityVarName}Mapper.selectById(${sampleId})).thenReturn(null);
        assertThatThrownBy(() -> ${entityVarName}Service.info(${sampleId}))
                .isInstanceOf(BaseBusinessException.class);

        Page<${entityName}DO> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(existing));
        when(${entityVarName}Mapper.select${entityName}Page(any(), any())).thenReturn(page);
        PageResult<${entityName}VO> result = ${entityVarName}Service.queryPage(new ${entityName}QueryDTO());
        assertThat(result.getTotal()).isEqualTo(1L);
    }

}
