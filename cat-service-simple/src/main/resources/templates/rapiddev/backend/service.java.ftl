package ${domainFullPackage}.service;

import com.cat.common.model.page.PageResult;
import ${domainFullPackage}.model.dto.${entityName}CreateDTO;
import ${domainFullPackage}.model.dto.${entityName}QueryDTO;
import ${domainFullPackage}.model.dto.${entityName}UpdateDTO;
import ${domainFullPackage}.model.vo.${entityName}VO;

/**
 * ${tableComment}业务接口
 */
public interface ${entityName}Service {

    /**
     * 新增${tableComment}
     */
    ${primaryKey.javaType} add(${entityName}CreateDTO dto);

    /**
     * 删除${tableComment}
     */
    void delete(${primaryKey.javaType} ${primaryKey.fieldName});

    /**
     * 修改${tableComment}
     */
    void update(${entityName}UpdateDTO dto);

    /**
     * 查询${tableComment}详情（不存在时抛出业务异常）
     */
    ${entityName}VO info(${primaryKey.javaType} ${primaryKey.fieldName});

    /**
     * 分页查询${tableComment}列表
     */
    PageResult<${entityName}VO> queryPage(${entityName}QueryDTO query);

}
