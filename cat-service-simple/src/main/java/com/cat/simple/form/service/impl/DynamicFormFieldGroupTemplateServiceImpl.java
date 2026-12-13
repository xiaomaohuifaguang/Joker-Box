package com.cat.simple.form.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.simple.form.mapper.DynamicFormFieldGroupTemplateMapper;
import com.cat.simple.form.model.convert.DynamicFormFieldGroupTemplateConvert;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateUpdateDTO;
import com.cat.simple.form.model.entity.DynamicFormFieldGroupTemplateDO;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupTemplateVO;
import com.cat.simple.form.service.DynamicFormFieldGroupTemplateService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 动态表单字段分组模板业务实现
 */
@Service
@RequiredArgsConstructor
public class DynamicFormFieldGroupTemplateServiceImpl implements DynamicFormFieldGroupTemplateService {

    private final DynamicFormFieldGroupTemplateMapper dynamicFormFieldGroupTemplateMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(DynamicFormFieldGroupTemplateCreateDTO dto) {
        DynamicFormFieldGroupTemplateDO entity = DynamicFormFieldGroupTemplateConvert.INSTANCE.toDO(dto);
        dynamicFormFieldGroupTemplateMapper.insert(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        requireExisting(id);
        dynamicFormFieldGroupTemplateMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(DynamicFormFieldGroupTemplateUpdateDTO dto) {
        DynamicFormFieldGroupTemplateDO existing = requireExisting(dto.getId());
        existing.setTitle(dto.getTitle())
                .setDescription(dto.getDescription())
                .setFieldsTemplate(dto.getFieldsTemplate())
                .setLinkageRules(dto.getLinkageRules());
        dynamicFormFieldGroupTemplateMapper.updateById(existing);
    }

    @Override
    public DynamicFormFieldGroupTemplateVO info(Integer id) {
        return DynamicFormFieldGroupTemplateConvert.INSTANCE.toVO(requireExisting(id));
    }

    @Override
    public PageResult<DynamicFormFieldGroupTemplateVO> queryPage(DynamicFormFieldGroupTemplateQueryDTO query) {
        IPage<DynamicFormFieldGroupTemplateDO> page = dynamicFormFieldGroupTemplateMapper
                .selectGroupTemplatePage(PageUtils.toPage(query), query);
        return PageUtils.toPageResult(page, DynamicFormFieldGroupTemplateConvert.INSTANCE::toVO);
    }

    private DynamicFormFieldGroupTemplateDO requireExisting(Integer id) {
        if (id == null) {
            throw new BaseBusinessException("字段分组模板 ID 不能为空");
        }
        DynamicFormFieldGroupTemplateDO existing = dynamicFormFieldGroupTemplateMapper.selectById(id);
        if (existing == null) {
            throw new BaseBusinessException("字段分组模板不存在");
        }
        return existing;
    }

}
