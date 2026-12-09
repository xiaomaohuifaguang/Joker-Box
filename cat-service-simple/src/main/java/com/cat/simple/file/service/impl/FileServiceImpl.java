package com.cat.simple.file.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.s3.S3Service;
import com.cat.common.s3.config.S3Properties;
import com.cat.common.security.util.SecurityUtils;
import com.cat.common.web.util.ServletUtils;
import com.cat.simple.file.config.FileProperties;
import com.cat.simple.file.constant.FileConstants;
import com.cat.simple.file.enums.FileTypeEnum;
import com.cat.simple.file.mapper.FileInfoMapper;
import com.cat.simple.file.model.convert.FileInfoConvert;
import com.cat.simple.file.model.entity.FileInfoDO;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.file.service.FileService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 文件管理与对象存储业务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileServiceImpl implements FileService {

    private final FileInfoMapper fileInfoMapper;
    private final S3Service s3Service;
    private final S3Properties s3Properties;
    private final ObjectMapper objectMapper;
    private final FileProperties fileProperties;

    private volatile boolean bucketReady = false;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FileInfoVO upload(MultipartFile uploadFile, String parentId) {
        String safeParentId = normalizeParentId(parentId);
        Integer userId = SecurityUtils.getUserId();
        if (!FileConstants.ROOT_PARENT_ID.equals(safeParentId) && !existsFolder(safeParentId, userId)) {
            throw new BaseBusinessException("父级文件夹不存在");
        }
        return uploadInternal(uploadFile, safeParentId, FileConstants.CLOUD_DRIVE_PREFIX + userId + "/", userId);
    }

    @Override
    public void uploadAvatar(MultipartFile uploadFile) {
        uploadAvatar(uploadFile, SecurityUtils.getUserId());
    }

    @Override
    public void uploadAvatar(MultipartFile uploadFile, Integer userId) {
        validateUploadFile(uploadFile);
        if (userId == null) {
            throw new BaseBusinessException("用户 ID 不能为空");
        }
        if (!SecurityUtils.isAdmin() && uploadFile.getSize() > fileProperties.getMaxAvatarSizeBytes()) {
            throw new BaseBusinessException("头像文件大小超出限制");
        }

        ensureBucketReady();
        String objectKey = FileConstants.AVATAR_PREFIX + userId;
        String contentType = resolveContentType(uploadFile);
        try (InputStream inputStream = uploadFile.getInputStream()) {
            s3Service.putObject(bucketName(), objectKey, inputStream, uploadFile.getSize(), contentType);
        } catch (IOException e) {
            log.error("头像上传失败 [userId={}]", userId, e);
            throw new BaseBusinessException("头像上传失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FileInfoVO createFolder(String fileName, String parentId) {
        if (!StringUtils.hasText(fileName)) {
            throw new BaseBusinessException("文件夹名称不能为空");
        }
        String trimmedName = sanitizeFilename(fileName);
        String safeParentId = normalizeParentId(parentId);
        Integer userId = SecurityUtils.getUserId();

        if (!FileConstants.ROOT_PARENT_ID.equals(safeParentId) && !existsFolder(safeParentId, userId)) {
            throw new BaseBusinessException("父级文件夹不存在");
        }

        Long count = fileInfoMapper.selectCount(Wrappers.<FileInfoDO>lambdaQuery()
                .eq(FileInfoDO::getUserId, userId)
                .eq(FileInfoDO::getParentId, safeParentId)
                .eq(FileInfoDO::getFilename, trimmedName)
                .eq(FileInfoDO::getType, FileTypeEnum.FOLDER.getCode()));
        if (count != null && count > 0) {
            throw new BaseBusinessException("当前目录下已存在同名文件夹");
        }

        FileInfoDO entity = new FileInfoDO();
        entity.setId(randomFileId());
        entity.setFilename(trimmedName);
        entity.setType(FileTypeEnum.FOLDER.getCode());
        entity.setParentId(safeParentId);
        entity.setSize(0L);
        entity.setUserId(userId);
        fileInfoMapper.insert(entity);
        return FileInfoConvert.INSTANCE.toVO(entity);
    }

    @Override
    public void download(String fileId, HttpServletRequest request, HttpServletResponse response) {
        FileInfoDO fileInfo = fileInfoMapper.selectById(fileId);
        if (fileInfo == null || !FileTypeEnum.FILE.getCode().equals(fileInfo.getType())) {
            writeNotFound(response, "文件不存在");
            return;
        }
        String objectKey = FileConstants.CLOUD_DRIVE_PREFIX + fileInfo.getUserId() + "/" + fileInfo.getId();
        streamS3File(fileInfo, objectKey, request, response);
    }

    @Override
    public void downloadAvatar(Integer userId, HttpServletResponse response) {
        if (userId == null) {
            writeNotFound(response, "头像不存在");
            return;
        }
        String objectKey = FileConstants.AVATAR_PREFIX + userId;
        if (!s3Service.existsObject(bucketName(), objectKey)) {
            writeNotFound(response, "头像不存在");
            return;
        }

        try (InputStream inputStream = s3Service.getObject(bucketName(), objectKey)) {
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            response.setHeader(HttpHeaders.CACHE_CONTROL, "public, max-age=300");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                    "inline; filename=\"" + encodeFilename(String.valueOf(userId)) + "\"");
            OutputStream outputStream = response.getOutputStream();
            inputStream.transferTo(outputStream);
            outputStream.flush();
        } catch (ClientAbortException e) {
            log.debug("客户端中断头像下载 [userId={}]: {}", userId, e.getMessage());
        } catch (Exception e) {
            log.error("头像下载失败 [userId={}]", userId, e);
            writeNotFound(response, "头像不存在");
        }
    }

    @Override
    public List<FileInfoVO> list(String parentId) {
        String safeParentId = normalizeParentId(parentId);
        Integer userId = SecurityUtils.getUserId();
        if (!FileConstants.ROOT_PARENT_ID.equals(safeParentId) && !existsFolder(safeParentId, userId)) {
            throw new BaseBusinessException("父级文件夹不存在");
        }

        List<FileInfoDO> list = fileInfoMapper.selectList(Wrappers.<FileInfoDO>lambdaQuery()
                .eq(FileInfoDO::getUserId, userId)
                .eq(FileInfoDO::getParentId, safeParentId)
                .in(FileInfoDO::getType, FileTypeEnum.FILE.getCode(), FileTypeEnum.FOLDER.getCode())
                .orderByDesc(FileInfoDO::getType, FileInfoDO::getCreateTime));
        return FileInfoConvert.INSTANCE.toVOList(list);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String fileId) {
        Integer userId = SecurityUtils.getUserId();
        FileInfoDO fileInfo = fileInfoMapper.selectOne(Wrappers.<FileInfoDO>lambdaQuery()
                .eq(FileInfoDO::getUserId, userId)
                .eq(FileInfoDO::getId, fileId));
        if (fileInfo == null) {
            throw new BaseBusinessException("文件不存在");
        }

        if (FileTypeEnum.FOLDER.getCode().equals(fileInfo.getType())) {
            Long childCount = fileInfoMapper.selectCount(Wrappers.<FileInfoDO>lambdaQuery()
                    .eq(FileInfoDO::getUserId, userId)
                    .eq(FileInfoDO::getParentId, fileInfo.getId()));
            if (childCount != null && childCount > 0) {
                throw new BaseBusinessException("请先删除文件夹里的内容");
            }
        }

        fileInfoMapper.deleteById(fileId);

        // 仅在数据库事务提交后删除对应的 S3 文件对象，并修正旧版误用 username 拼接路径的 Bug
        if (FileTypeEnum.FILE.getCode().equals(fileInfo.getType())) {
            String bucket = bucketName();
            String objectKey = FileConstants.CLOUD_DRIVE_PREFIX + fileInfo.getUserId() + "/" + fileInfo.getId();
            TransactionUtils.afterCommit(() -> {
                try {
                    s3Service.removeObject(bucket, objectKey);
                } catch (Exception e) {
                    log.error("删除 S3 对象失败 [bucket={}, key={}]", bucket, objectKey, e);
                }
            });
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void rename(String fileId, String filename) {
        if (!StringUtils.hasText(filename)) {
            throw new BaseBusinessException("名称不能为空");
        }
        String trimmedName = sanitizeFilename(filename);
        Integer userId = SecurityUtils.getUserId();
        FileInfoDO fileInfo = fileInfoMapper.selectOne(Wrappers.<FileInfoDO>lambdaQuery()
                .eq(FileInfoDO::getUserId, userId)
                .eq(FileInfoDO::getId, fileId));
        if (fileInfo == null) {
            throw new BaseBusinessException("文件不存在");
        }
        if (Objects.equals(fileInfo.getFilename(), trimmedName)) {
            return;
        }

        if (FileTypeEnum.FOLDER.getCode().equals(fileInfo.getType())) {
            Long duplicateCount = fileInfoMapper.selectCount(Wrappers.<FileInfoDO>lambdaQuery()
                    .eq(FileInfoDO::getUserId, userId)
                    .eq(FileInfoDO::getParentId, fileInfo.getParentId())
                    .eq(FileInfoDO::getFilename, trimmedName)
                    .eq(FileInfoDO::getType, FileTypeEnum.FOLDER.getCode())
                    .ne(FileInfoDO::getId, fileId));
            if (duplicateCount != null && duplicateCount > 0) {
                throw new BaseBusinessException("当前目录下已存在同名文件夹");
            }
        }

        fileInfo.setFilename(trimmedName);
        fileInfoMapper.updateById(fileInfo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FileInfoVO uploadDynamicForm(MultipartFile uploadFile) {
        return uploadInternal(uploadFile, FileConstants.DYNAMIC_FORM_PREFIX, FileConstants.DYNAMIC_FORM_PREFIX, SecurityUtils.getUserId());
    }

    @Override
    public void downloadDynamicForm(String fileId, HttpServletRequest request, HttpServletResponse response) {
        FileInfoDO fileInfo = fileInfoMapper.selectById(fileId);
        if (fileInfo == null) {
            writeNotFound(response, "文件不存在");
            return;
        }
        streamS3File(fileInfo, FileConstants.DYNAMIC_FORM_PREFIX + fileInfo.getId(), request, response);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FileInfoVO uploadAgentFile(MultipartFile file) {
        return uploadInternal(file, FileConstants.AGENT_FILE_PREFIX, FileConstants.AGENT_FILE_PREFIX, SecurityUtils.getUserId());
    }

    @Override
    public void downloadAgentFile(String fileId, HttpServletRequest request, HttpServletResponse response) {
        FileInfoDO fileInfo = fileInfoMapper.selectById(fileId);
        if (fileInfo == null) {
            writeNotFound(response, "文件不存在");
            return;
        }
        streamS3File(fileInfo, FileConstants.AGENT_FILE_PREFIX + fileInfo.getId(), request, response);
    }

    @Override
    public String getAgentFileBase64(String fileId) {
        FileInfoDO fileInfo = requireAgentFile(fileId);
        return s3Service.getBase64(bucketName(), FileConstants.AGENT_FILE_PREFIX + fileInfo.getId());
    }

    @Override
    public String getAgentFileBase64WithoutMimeType(String fileId) {
        FileInfoDO fileInfo = requireAgentFile(fileId);
        return s3Service.getBase64WithoutMimeType(bucketName(), FileConstants.AGENT_FILE_PREFIX + fileInfo.getId());
    }

    @Override
    public FileInfoVO getAgentFileInfoById(String fileId) {
        FileInfoDO entity = fileInfoMapper.selectOne(Wrappers.<FileInfoDO>lambdaQuery()
                .eq(FileInfoDO::getParentId, FileConstants.AGENT_FILE_PREFIX)
                .eq(FileInfoDO::getId, fileId));
        return entity == null ? null : FileInfoConvert.INSTANCE.toVO(entity);
    }

    @Override
    public String saveLocalAgentFileById(String fileId) {
        FileInfoDO fileInfo = requireAgentFile(fileId);
        Path baseDir = StringUtils.hasText(fileProperties.getLocalTmpDir())
                ? Path.of(fileProperties.getLocalTmpDir())
                : Path.of(System.getProperty("java.io.tmpdir"), "joker-box", "tmp");
        Path destination = baseDir.resolve(randomFileId()).resolve(sanitizeFilename(fileInfo.getFilename()));

        try (InputStream inputStream = s3Service.getObject(bucketName(), FileConstants.AGENT_FILE_PREFIX + fileInfo.getId())) {
            Files.createDirectories(destination.getParent());
            Files.copy(inputStream, destination, StandardCopyOption.REPLACE_EXISTING);
            return destination.toAbsolutePath().toString();
        } catch (Exception e) {
            log.error("保存 Agent 文件到本地失败 [fileId={}]", fileId, e);
            throw new BaseBusinessException("保存文件到本地失败");
        }
    }

    /* ========== 内部辅助方法 ========== */

    private FileInfoVO uploadInternal(MultipartFile uploadFile, String parentId, String s3Prefix, Integer userId) {
        validateUploadFile(uploadFile);
        if (!SecurityUtils.isAdmin() && uploadFile.getSize() > fileProperties.getMaxNormalUserSizeBytes()) {
            throw new BaseBusinessException("单文件大小超出限制（普通用户上限 100MB）");
        }

        ensureBucketReady();
        String bucket = bucketName();
        String fileId = randomFileId();
        String contentType = resolveContentType(uploadFile);
        String originalFilename = sanitizeFilename(uploadFile.getOriginalFilename());
        String objectKey = s3Prefix + fileId;

        // 同步流式上传至 S3，避免请求结束后 Multipart 临时文件被清理导致异步上传失败
        try (InputStream inputStream = uploadFile.getInputStream()) {
            s3Service.putObject(bucket, objectKey, inputStream, uploadFile.getSize(), contentType);
        } catch (Exception e) {
            log.error("文件上传 S3 失败 [bucket={}, key={}]", bucket, objectKey, e);
            throw new BaseBusinessException("文件上传失败");
        }

        FileInfoDO entity = new FileInfoDO();
        entity.setId(fileId);
        entity.setFilename(originalFilename);
        entity.setType(FileTypeEnum.FILE.getCode());
        entity.setParentId(parentId);
        entity.setSize(uploadFile.getSize());
        entity.setContentType(contentType);
        entity.setUserId(userId);

        try {
            fileInfoMapper.insert(entity);
        } catch (Exception e) {
            // 数据库落库失败时补偿清理已上传的 S3 对象，避免孤儿文件
            try {
                s3Service.removeObject(bucket, objectKey);
            } catch (Exception cleanupEx) {
                log.error("补偿删除 S3 孤儿对象失败 [bucket={}, key={}]", bucket, objectKey, cleanupEx);
            }
            throw e;
        }
        return FileInfoConvert.INSTANCE.toVO(entity);
    }

    private void streamS3File(FileInfoDO fileInfo,
                              String objectKey,
                              HttpServletRequest request,
                              HttpServletResponse response) {
        long fileLength = fileInfo.getSize() == null ? 0L : fileInfo.getSize();
        String contentType = StringUtils.hasText(fileInfo.getContentType())
                ? fileInfo.getContentType()
                : MediaType.APPLICATION_OCTET_STREAM_VALUE;

        try {
            response.setContentType(contentType);
            response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                    "inline; filename=\"" + encodeFilename(fileInfo.getFilename()) + "\"");

            String rangeHeader = request == null ? null : request.getHeader(HttpHeaders.RANGE);
            if (StringUtils.hasText(rangeHeader) && rangeHeader.startsWith("bytes=") && fileLength > 0) {
                long[] range = parseRange(rangeHeader, fileLength);
                if (range == null) {
                    response.setStatus(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE.value());
                    response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + fileLength);
                    return;
                }
                long start = range[0];
                long end = range[1];
                long contentLength = end - start + 1;

                response.setStatus(HttpStatus.PARTIAL_CONTENT.value());
                response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + fileLength);
                response.setHeader(HttpHeaders.CONTENT_LENGTH, String.valueOf(contentLength));

                try (InputStream inputStream = s3Service.getObject(bucketName(), objectKey, start, contentLength)) {
                    OutputStream outputStream = response.getOutputStream();
                    inputStream.transferTo(outputStream);
                    outputStream.flush();
                }
            } else {
                if (fileLength > 0) {
                    response.setHeader(HttpHeaders.CONTENT_LENGTH, String.valueOf(fileLength));
                }
                try (InputStream inputStream = s3Service.getObject(bucketName(), objectKey)) {
                    OutputStream outputStream = response.getOutputStream();
                    inputStream.transferTo(outputStream);
                    outputStream.flush();
                }
            }
        } catch (ClientAbortException e) {
            log.debug("客户端中断文件下载 [fileId={}]: {}", fileInfo.getId(), e.getMessage());
        } catch (Exception e) {
            log.error("文件下载失败 [fileId={}, key={}]", fileInfo.getId(), objectKey, e);
            if (!response.isCommitted()) {
                writeNotFound(response, "文件不存在或已失效");
            }
        }
    }

    private long[] parseRange(String rangeHeader, long fileLength) {
        try {
            String spec = rangeHeader.substring("bytes=".length()).trim();
            int commaIdx = spec.indexOf(',');
            if (commaIdx > 0) {
                spec = spec.substring(0, commaIdx).trim();
            }
            String[] parts = spec.split("-", -1);
            if (parts.length != 2) {
                return null;
            }
            long start;
            long end;
            if (!StringUtils.hasText(parts[0])) {
                // 后缀字节范围：bytes=-500
                long suffixLen = Long.parseLong(parts[1].trim());
                if (suffixLen <= 0) {
                    return null;
                }
                start = Math.max(0L, fileLength - suffixLen);
                end = fileLength - 1;
            } else {
                start = Long.parseLong(parts[0].trim());
                end = StringUtils.hasText(parts[1]) ? Long.parseLong(parts[1].trim()) : fileLength - 1;
            }
            if (start < 0 || start >= fileLength || end < start) {
                return null;
            }
            end = Math.min(end, fileLength - 1);
            return new long[]{start, end};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void writeNotFound(HttpServletResponse response, String message) {
        if (response == null || response.isCommitted()) {
            return;
        }
        response.setStatus(HttpStatus.NOT_FOUND.value());
        try {
            ServletUtils.writeJson(response,
                    HttpResult.back(HttpResultStatus.NOT_FOUND, null, message),
                    objectMapper);
        } catch (IOException e) {
            log.debug("输出 404 响应失败: {}", e.getMessage());
        }
    }

    private void ensureBucketReady() {
        if (bucketReady) {
            return;
        }
        synchronized (this) {
            if (!bucketReady) {
                String bucket = bucketName();
                if (!s3Service.isExists(bucket)) {
                    s3Service.createBucket(bucket);
                }
                bucketReady = true;
            }
        }
    }

    private String bucketName() {
        String name = s3Properties.getBucketName();
        if (!StringUtils.hasText(name)) {
            throw new IllegalStateException("cat.s3.bucket-name 未配置");
        }
        return name.trim();
    }

    private FileInfoDO requireAgentFile(String fileId) {
        FileInfoDO fileInfo = fileInfoMapper.selectOne(Wrappers.<FileInfoDO>lambdaQuery()
                .eq(FileInfoDO::getParentId, FileConstants.AGENT_FILE_PREFIX)
                .eq(FileInfoDO::getId, fileId));
        if (fileInfo == null) {
            throw new BaseBusinessException("文件不存在");
        }
        return fileInfo;
    }

    private boolean existsFolder(String folderId, Integer userId) {
        return fileInfoMapper.exists(Wrappers.<FileInfoDO>lambdaQuery()
                .eq(FileInfoDO::getUserId, userId)
                .eq(FileInfoDO::getId, folderId)
                .eq(FileInfoDO::getType, FileTypeEnum.FOLDER.getCode()));
    }

    private void validateUploadFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BaseBusinessException("上传文件不能为空");
        }
    }

    private String normalizeParentId(String parentId) {
        return StringUtils.hasText(parentId) ? parentId.trim() : FileConstants.ROOT_PARENT_ID;
    }

    private String resolveContentType(MultipartFile file) {
        return StringUtils.hasText(file.getContentType())
                ? file.getContentType()
                : MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }

    private String sanitizeFilename(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "unnamed";
        }
        String name = raw.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        return StringUtils.hasText(name) ? name : "unnamed";
    }

    private String encodeFilename(String filename) {
        String safe = StringUtils.hasText(filename) ? filename : "file";
        return URLEncoder.encode(safe, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private String randomFileId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

}
