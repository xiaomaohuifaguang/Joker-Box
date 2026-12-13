package com.cat.simple.form.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.simple.form.mapper.DynamicFormFieldTemplateMapper;
import com.cat.simple.form.model.convert.DynamicFormFieldTemplateConvert;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateUpdateDTO;
import com.cat.simple.form.model.entity.DynamicFormFieldTemplateDO;
import com.cat.simple.form.model.vo.DynamicFormFieldTemplateVO;
import com.cat.simple.form.service.DynamicFormFieldTemplateService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 动态表单字段模板业务实现
 */
@Service
@RequiredArgsConstructor
public class DynamicFormFieldTemplateServiceImpl implements DynamicFormFieldTemplateService {

    private final DynamicFormFieldTemplateMapper dynamicFormFieldTemplateMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(DynamicFormFieldTemplateCreateDTO dto) {
        DynamicFormFieldTemplateDO entity = DynamicFormFieldTemplateConvert.INSTANCE.toDO(dto);
        dynamicFormFieldTemplateMapper.insert(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        requireExisting(id);
        dynamicFormFieldTemplateMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(DynamicFormFieldTemplateUpdateDTO dto) {
        DynamicFormFieldTemplateDO existing = requireExisting(dto.getId());
        existing.setTitle(dto.getTitle())
                .setDescription(dto.getDescription())
                .setFieldTemplate(dto.getFieldTemplate());
        dynamicFormFieldTemplateMapper.updateById(existing);
    }

    @Override
    public DynamicFormFieldTemplateVO info(Integer id) {
        return DynamicFormFieldTemplateConvert.INSTANCE.toVO(requireExisting(id));
    }

    @Override
    public PageResult<DynamicFormFieldTemplateVO> queryPage(DynamicFormFieldTemplateQueryDTO query) {
        IPage<DynamicFormFieldTemplateDO> page = dynamicFormFieldTemplateMapper
                .selectFieldTemplatePage(PageUtils.toPage(query), query);
        return PageUtils.toPageResult(page, DynamicFormFieldTemplateConvert.INSTANCE::toVO);
    }

    private DynamicFormFieldTemplateDO requireExisting(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("字段模板 ID 不能为空");
        }
        DynamicFormFieldTemplateDO existing = dynamicFormFieldTemplateMapper.selectById(id);
        if (existing == null) {
            throw new BaseBusinessException("字段模板不存在");
        }
        return existing;
    }

}
