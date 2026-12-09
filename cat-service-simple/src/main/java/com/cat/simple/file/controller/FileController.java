package com.cat.simple.file.controller;

import com.cat.common.model.response.HttpResult;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.file.service.FileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 文件服务接口
 */
@Tag(name = "文件管理")
@Validated
@RestController
@RequestMapping("/file")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @Operation(summary = "上传云盘文件")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public HttpResult<FileInfoVO> upload(
            @Parameter(description = "待上传文件", required = true)
            @RequestPart("uploadFile") MultipartFile uploadFile,
            @Parameter(description = "父级文件夹 ID（根目录为 0）")
            @RequestParam(value = "parentId", defaultValue = "0") String parentId) {
        return HttpResult.back(fileService.upload(uploadFile, parentId));
    }

    @Operation(summary = "创建云盘文件夹")
    @PostMapping("/createFolder")
    public HttpResult<FileInfoVO> createFolder(
            @Parameter(description = "文件夹名称", required = true)
            @NotBlank(message = "文件夹名称不能为空") @RequestParam String fileName,
            @Parameter(description = "父级文件夹 ID（根目录为 0）")
            @RequestParam(value = "parentId", defaultValue = "0") String parentId) {
        return HttpResult.back(fileService.createFolder(fileName, parentId));
    }

    @Operation(summary = "下载云盘文件（支持 Range 断点续传）")
    @GetMapping("/download")
    public void download(
            @Parameter(description = "文件唯一 ID", required = true)
            @NotBlank(message = "文件 ID 不能为空") @RequestParam String fileId,
            HttpServletRequest request,
            HttpServletResponse response) {
        fileService.download(fileId, request, response);
    }

    @Operation(summary = "查询云盘目录列表")
    @GetMapping("/list")
    public HttpResult<List<FileInfoVO>> list(
            @Parameter(description = "父级文件夹 ID（根目录为 0）")
            @RequestParam(value = "parentId", defaultValue = "0") String parentId) {
        return HttpResult.back(fileService.list(parentId));
    }

    @Operation(summary = "删除文件或空文件夹")
    @PostMapping("/delete")
    public HttpResult<Void> delete(
            @Parameter(description = "文件或文件夹 ID", required = true)
            @NotBlank(message = "文件 ID 不能为空") @RequestParam String fileId) {
        fileService.delete(fileId);
        return HttpResult.back();
    }

    @Operation(summary = "重命名文件或文件夹")
    @PostMapping("/rename")
    public HttpResult<Void> rename(
            @Parameter(description = "文件或文件夹 ID", required = true)
            @NotBlank(message = "文件 ID 不能为空") @RequestParam String fileId,
            @Parameter(description = "新名称", required = true)
            @NotBlank(message = "新名称不能为空") @RequestParam String filename) {
        fileService.rename(fileId, filename);
        return HttpResult.back();
    }

    @Operation(summary = "上传动态表单附件")
    @PostMapping(value = "/uploadDynamicForm", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public HttpResult<FileInfoVO> uploadDynamicForm(
            @Parameter(description = "待上传附件", required = true)
            @RequestPart("uploadFile") MultipartFile uploadFile) {
        return HttpResult.back(fileService.uploadDynamicForm(uploadFile));
    }

    @Operation(summary = "下载动态表单附件")
    @GetMapping("/downloadDynamicForm")
    public void downloadDynamicForm(
            @Parameter(description = "文件唯一 ID", required = true)
            @NotBlank(message = "文件 ID 不能为空") @RequestParam String fileId,
            HttpServletRequest request,
            HttpServletResponse response) {
        fileService.downloadDynamicForm(fileId, request, response);
    }

}
