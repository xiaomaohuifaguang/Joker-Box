package com.cat.simple.rapiddev.service;

import com.cat.simple.rapiddev.model.dto.CodeGenRequestDTO;
import com.cat.simple.rapiddev.model.vo.CodeGenPreviewVO;
import com.cat.simple.rapiddev.model.vo.TableSummaryVO;
import jakarta.servlet.http.HttpServletResponse;

import java.util.List;

/**
 * 代码生成与元数据探测业务接口
 */
public interface RapidDevelopmentService {

    /**
     * 查询当前数据库全部业务表摘要（支持按表名或注释关键字筛选）
     */
    List<TableSummaryVO> listTables(String search);

    /**
     * 预览指定表生成的全套代码文件与目录结构说明
     */
    CodeGenPreviewVO generate(CodeGenRequestDTO request);

    /**
     * 将生成的代码文件按规范目录结构打包为 UTF-8 ZIP 流输出下载
     */
    void downloadZip(CodeGenRequestDTO request, HttpServletResponse response);

}
