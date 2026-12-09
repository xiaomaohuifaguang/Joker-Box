package com.cat.simple.file.service;

import com.cat.simple.file.model.vo.FileInfoVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 文件管理与对象存储业务接口
 */
public interface FileService {

    /**
     * 云盘文件上传
     */
    FileInfoVO upload(MultipartFile uploadFile, String parentId);

    /**
     * 当前登录用户头像上传
     */
    void uploadAvatar(MultipartFile uploadFile);

    /**
     * 指定用户头像上传
     */
    void uploadAvatar(MultipartFile uploadFile, Integer userId);

    /**
     * 创建云盘文件夹
     */
    FileInfoVO createFolder(String fileName, String parentId);

    /**
     * 下载云盘文件（支持 HTTP Range 断点续传与流媒体播放）
     */
    void download(String fileId, HttpServletRequest request, HttpServletResponse response);

    /**
     * 下载指定用户头像
     */
    void downloadAvatar(Integer userId, HttpServletResponse response);

    /**
     * 查询当前用户指定目录下的文件与文件夹列表
     */
    List<FileInfoVO> list(String parentId);

    /**
     * 删除文件或空文件夹
     */
    void delete(String fileId);

    /**
     * 重命名文件或文件夹
     */
    void rename(String fileId, String filename);

    /**
     * 动态表单附件上传
     */
    FileInfoVO uploadDynamicForm(MultipartFile uploadFile);

    /**
     * 动态表单附件下载
     */
    void downloadDynamicForm(String fileId, HttpServletRequest request, HttpServletResponse response);

    /**
     * AI Agent 文件上传（供后续 AI 模块复用）
     */
    FileInfoVO uploadAgentFile(MultipartFile file);

    /**
     * AI Agent 文件下载
     */
    void downloadAgentFile(String fileId, HttpServletRequest request, HttpServletResponse response);

    /**
     * 获取 AI Agent 文件 Base64（带 data URI 前缀）
     */
    String getAgentFileBase64(String fileId);

    /**
     * 获取 AI Agent 文件纯 Base64（不带 mimeType 前缀）
     */
    String getAgentFileBase64WithoutMimeType(String fileId);

    /**
     * 按 ID 查询 AI Agent 文件元信息
     */
    FileInfoVO getAgentFileInfoById(String fileId);

    /**
     * 将 AI Agent 文件落盘到本地临时目录并返回绝对路径
     */
    String saveLocalAgentFileById(String fileId);

}
