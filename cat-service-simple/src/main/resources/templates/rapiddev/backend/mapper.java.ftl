package ${domainFullPackage}.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import ${domainFullPackage}.model.dto.${entityName}QueryDTO;
import ${domainFullPackage}.model.entity.${entityName}DO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * ${tableComment} Mapper（{@code ${tableName}}）
 */
@Mapper
public interface ${entityName}Mapper extends BaseMapper<${entityName}DO> {

    /**
     * 分页查询${tableComment}列表
     */
    IPage<${entityName}DO> select${entityName}Page(IPage<${entityName}DO> page,
                                                 @Param("query") ${entityName}QueryDTO query);

}
