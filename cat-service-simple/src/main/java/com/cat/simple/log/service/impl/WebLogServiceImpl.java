package com.cat.simple.log.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.simple.log.mapper.WebLogMapper;
import com.cat.simple.log.model.convert.WebLogConvert;
import com.cat.simple.log.model.dto.WebLogQueryDTO;
import com.cat.simple.log.model.entity.WebLogDO;
import com.cat.simple.log.model.vo.WebLogVO;
import com.cat.simple.log.service.WebLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Web 请求审计日志服务实现
 */
@Service
@RequiredArgsConstructor
public class WebLogServiceImpl implements WebLogService {

    private final WebLogMapper webLogMapper;

    @Override
    public void save(WebLogDO entity) {
        webLogMapper.insert(entity);
    }

    @Override
    public WebLogVO info(Integer id) {
        WebLogDO entity = webLogMapper.selectById(id);
        if (entity == null) {
            throw new BaseBusinessException("日志记录不存在");
        }
        return WebLogConvert.INSTANCE.toVO(entity);
    }

    @Override
    public PageResult<WebLogVO> queryPage(WebLogQueryDTO query) {
        WebLogQueryDTO param = query == null ? new WebLogQueryDTO() : query;
        IPage<WebLogVO> mpPage = webLogMapper.selectWebLogPage(PageUtils.toPage(param), param);
        return PageUtils.toPageResult(mpPage);
    }

}
