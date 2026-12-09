package com.cat.simple.file.service.impl;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.s3.S3Service;
import com.cat.common.s3.config.S3Properties;
import com.cat.simple.file.config.FileProperties;
import com.cat.simple.file.constant.FileConstants;
import com.cat.simple.file.enums.FileTypeEnum;
import com.cat.simple.file.mapper.FileInfoMapper;
import com.cat.simple.file.model.entity.FileInfoDO;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.support.TestSecuritySupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * FileServiceImpl L1 纯单元测试：覆盖文件大小限制、S3 孤儿清理、非空目录保护、Range 206/416 与 404 响应。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FileServiceImpl 文件服务单元测试")
class FileServiceImplTest {

    @Mock
    private FileInfoMapper fileInfoMapper;
    @Mock
    private S3Service s3Service;

    private S3Properties s3Properties;
    private FileProperties fileProperties;
    private FileServiceImpl fileService;

    @BeforeEach
    void setUp() {
        s3Properties = new S3Properties();
        s3Properties.setBucketName("test-bucket");
        fileProperties = new FileProperties();
        fileService = new FileServiceImpl(fileInfoMapper, s3Service, s3Properties, new ObjectMapper(), fileProperties);
    }

    @AfterEach
    void tearDown() {
        TestSecuritySupport.clear();
    }

    @Test
    @DisplayName("普通用户上传超过大小上限应被拒绝，管理员应放行上传")
    void uploadShouldEnforceSizeLimitForNormalUserOnly() {
        // given
        fileProperties.setMaxNormalUserSizeBytes(10L);
        MockMultipartFile bigFile = new MockMultipartFile(
                "file", "big.txt", "text/plain", "0123456789ABCDEF".getBytes(StandardCharsets.UTF_8));

        // 普通用户被拒
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());
        assertThatThrownBy(() -> fileService.upload(bigFile, FileConstants.ROOT_PARENT_ID))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("超出限制");
        verifyNoInteractions(s3Service, fileInfoMapper);

        // 管理员放行
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.adminUser());
        when(s3Service.isExists("test-bucket")).thenReturn(true);

        FileInfoVO vo = fileService.upload(bigFile, FileConstants.ROOT_PARENT_ID);

        assertThat(vo.getFilename()).isEqualTo("big.txt");
        assertThat(vo.getSize()).isEqualTo(16L);
        verify(s3Service).putObject(eq("test-bucket"), startsWith(FileConstants.CLOUD_DRIVE_PREFIX + "1/"), any(), eq(16L), eq("text/plain"));
        verify(fileInfoMapper).insert(any(FileInfoDO.class));
    }

    @Test
    @DisplayName("文件上传至 S3 后若数据库落库失败，应触发补偿删除 S3 孤儿对象")
    void uploadShouldCompensateRemoveS3OrphanWhenDbInsertFails() {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());
        when(s3Service.isExists("test-bucket")).thenReturn(true);
        doThrow(new RuntimeException("DB connection lost")).when(fileInfoMapper).insert(any(FileInfoDO.class));

        MockMultipartFile file = new MockMultipartFile(
                "file", "doc.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> fileService.upload(file, FileConstants.ROOT_PARENT_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("DB connection lost");

        verify(s3Service).putObject(eq("test-bucket"), startsWith(FileConstants.CLOUD_DRIVE_PREFIX + "1001/"), any(), eq(5L), eq("text/plain"));
        verify(s3Service).removeObject(eq("test-bucket"), startsWith(FileConstants.CLOUD_DRIVE_PREFIX + "1001/"));
    }

    @Test
    @DisplayName("删除非空文件夹应拒绝；删除文件应按 userId 路径清理 S3 对象")
    void deleteShouldGuardNonEmptyFolderAndRemoveS3ObjectByUserId() {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());

        // 非空目录拒绝删除
        FileInfoDO folder = new FileInfoDO();
        folder.setId("folder-1");
        folder.setUserId(1001);
        folder.setType(FileTypeEnum.FOLDER.getCode());
        when(fileInfoMapper.selectOne(any())).thenReturn(folder);
        when(fileInfoMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> fileService.delete("folder-1"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("请先删除文件夹里的内容");
        verify(fileInfoMapper, never()).deleteById(anyString());

        // 普通文件删除并删 S3
        FileInfoDO file = new FileInfoDO();
        file.setId("file-1");
        file.setUserId(1001);
        file.setType(FileTypeEnum.FILE.getCode());
        when(fileInfoMapper.selectOne(any())).thenReturn(file);

        fileService.delete("file-1");

        verify(fileInfoMapper).deleteById("file-1");
        verify(s3Service).removeObject("test-bucket", FileConstants.CLOUD_DRIVE_PREFIX + "1001/file-1");
    }

    @Test
    @DisplayName("文件下载应正确处理 404 缺失、206 合法 Range 与 416 非法 Range")
    void downloadShouldHandleNotFound206And416RangeBoundaries() throws Exception {
        // 1. 文件不存在 -> 404 JSON
        when(fileInfoMapper.selectById("missing")).thenReturn(null);
        MockHttpServletResponse resp404 = new MockHttpServletResponse();
        fileService.download("missing", new MockHttpServletRequest(), resp404);
        assertThat(resp404.getStatus()).isEqualTo(404);
        assertThat(resp404.getContentAsString()).contains("\"code\":404");

        // 准备 100 字节文件元数据
        FileInfoDO file = new FileInfoDO();
        file.setId("f-100");
        file.setUserId(1001);
        file.setFilename("video.mp4");
        file.setType(FileTypeEnum.FILE.getCode());
        file.setSize(100L);
        file.setContentType("video/mp4");
        when(fileInfoMapper.selectById("f-100")).thenReturn(file);

        // 2. 合法 Range: bytes=0-9 -> 206 Partial Content
        MockHttpServletRequest req206 = new MockHttpServletRequest();
        req206.addHeader(HttpHeaders.RANGE, "bytes=0-9");
        MockHttpServletResponse resp206 = new MockHttpServletResponse();
        String objectKey = FileConstants.CLOUD_DRIVE_PREFIX + "1001/f-100";
        when(s3Service.getObject("test-bucket", objectKey, 0L, 10L))
                .thenReturn(new ByteArrayInputStream("0123456789".getBytes(StandardCharsets.UTF_8)));

        fileService.download("f-100", req206, resp206);

        assertThat(resp206.getStatus()).isEqualTo(206);
        assertThat(resp206.getHeader(HttpHeaders.CONTENT_RANGE)).isEqualTo("bytes 0-9/100");
        assertThat(resp206.getHeader(HttpHeaders.CONTENT_LENGTH)).isEqualTo("10");
        assertThat(resp206.getContentAsString()).isEqualTo("0123456789");

        // 3. 越界 Range: bytes=200-300 -> 416
        MockHttpServletRequest req416 = new MockHttpServletRequest();
        req416.addHeader(HttpHeaders.RANGE, "bytes=200-300");
        MockHttpServletResponse resp416 = new MockHttpServletResponse();

        fileService.download("f-100", req416, resp416);

        assertThat(resp416.getStatus()).isEqualTo(416);
        assertThat(resp416.getHeader(HttpHeaders.CONTENT_RANGE)).isEqualTo("bytes */100");
        verify(s3Service, never()).getObject(eq("test-bucket"), eq(objectKey), eq(200L), anyLong());
    }

    @Test
    @DisplayName("头像不存在时应直接返回 404 JSON，不输出兜底图片")
    void downloadAvatarShouldReturn404JsonWhenMissing() throws Exception {
        when(s3Service.existsObject("test-bucket", FileConstants.AVATAR_PREFIX + "1001")).thenReturn(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        fileService.downloadAvatar(1001, response);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("\"code\":404").contains("头像不存在");
        verify(s3Service, never()).getObject(anyString(), anyString());
    }

    @Test
    @DisplayName("头像上传大小校验、成功上传与成功流式下载应正常工作")
    void avatarUploadAndDownloadShouldWork() throws Exception {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());
        fileProperties.setMaxAvatarSizeBytes(10L);

        MockMultipartFile bigAvatar = new MockMultipartFile(
                "uploadFile", "big.png", "image/png", "0123456789ABCDEF".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> fileService.uploadAvatar(bigAvatar))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("头像文件大小超出限制");

        MockMultipartFile okAvatar = new MockMultipartFile(
                "uploadFile", "ok.png", "image/png", "img".getBytes(StandardCharsets.UTF_8));
        when(s3Service.isExists("test-bucket")).thenReturn(false);

        fileService.uploadAvatar(okAvatar);

        verify(s3Service).createBucket("test-bucket");
        verify(s3Service).putObject(eq("test-bucket"), eq(FileConstants.AVATAR_PREFIX + "1001"), any(), eq(3L), eq("image/png"));

        when(s3Service.existsObject("test-bucket", FileConstants.AVATAR_PREFIX + "1001")).thenReturn(true);
        when(s3Service.getObject("test-bucket", FileConstants.AVATAR_PREFIX + "1001"))
                .thenReturn(new ByteArrayInputStream("img".getBytes(StandardCharsets.UTF_8)));
        MockHttpServletResponse response = new MockHttpServletResponse();
        fileService.downloadAvatar(1001, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("img");
    }

    @Test
    @DisplayName("创建文件夹、重名保护、目录列表与重命名应正常工作")
    void createFolderListAndRenameShouldWork() {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());

        when(fileInfoMapper.selectCount(any())).thenReturn(0L);
        FileInfoVO created = fileService.createFolder("  工作文档  ", FileConstants.ROOT_PARENT_ID);
        assertThat(created.getFilename()).isEqualTo("工作文档");
        verify(fileInfoMapper).insert(any(FileInfoDO.class));

        // 同名文件夹拒绝
        when(fileInfoMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> fileService.createFolder("工作文档", FileConstants.ROOT_PARENT_ID))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("当前目录下已存在同名文件夹");

        // 目录列表
        FileInfoDO item = new FileInfoDO();
        item.setId("f-1");
        item.setFilename("a.txt");
        item.setUserId(1001);
        item.setType(FileTypeEnum.FILE.getCode());
        when(fileInfoMapper.selectList(any())).thenReturn(List.of(item));
        assertThat(fileService.list(FileConstants.ROOT_PARENT_ID)).hasSize(1);

        // 重命名（相同名称短路，新名称更新）
        when(fileInfoMapper.selectOne(any())).thenReturn(item);
        fileService.rename("f-1", "a.txt");
        verify(fileInfoMapper, never()).updateById(any(FileInfoDO.class));

        fileService.rename("f-1", "dir/b.txt");
        assertThat(item.getFilename()).isEqualTo("b.txt");
        verify(fileInfoMapper).updateById(item);
    }

    @Test
    @DisplayName("动态表单文件、Agent 文件（含 Base64 与本地落盘）、全量下载与后缀 Range 应正常工作")
    void dynamicFormAgentFilesFullDownloadAndSuffixRangeShouldWork(@TempDir Path tempDir) throws Exception {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.adminUser());
        fileProperties.setLocalTmpDir(tempDir.toString());
        when(s3Service.isExists("test-bucket")).thenReturn(true);

        MockMultipartFile formFile = new MockMultipartFile(
                "uploadFile", "form.pdf", "application/pdf", "0123456789".getBytes(StandardCharsets.UTF_8));
        FileInfoVO formVo = fileService.uploadDynamicForm(formFile);
        assertThat(formVo.getParentId()).isEqualTo(FileConstants.DYNAMIC_FORM_PREFIX);

        FileInfoVO agentVo = fileService.uploadAgentFile(formFile);
        assertThat(agentVo.getParentId()).isEqualTo(FileConstants.AGENT_FILE_PREFIX);

        // 全量下载 + 后缀 Range（bytes=-4）
        FileInfoDO formDo = new FileInfoDO();
        formDo.setId("df-1");
        formDo.setFilename("form.pdf");
        formDo.setType(FileTypeEnum.FILE.getCode());
        formDo.setSize(10L);
        formDo.setContentType("application/pdf");
        when(fileInfoMapper.selectById("df-1")).thenReturn(formDo);
        when(s3Service.getObject("test-bucket", FileConstants.DYNAMIC_FORM_PREFIX + "df-1"))
                .thenReturn(new ByteArrayInputStream("0123456789".getBytes(StandardCharsets.UTF_8)));

        MockHttpServletResponse fullResp = new MockHttpServletResponse();
        fileService.downloadDynamicForm("df-1", new MockHttpServletRequest(), fullResp);
        assertThat(fullResp.getStatus()).isEqualTo(200);
        assertThat(fullResp.getContentAsString()).isEqualTo("0123456789");

        MockHttpServletRequest suffixReq = new MockHttpServletRequest();
        suffixReq.addHeader(HttpHeaders.RANGE, "bytes=-4");
        MockHttpServletResponse suffixResp = new MockHttpServletResponse();
        when(s3Service.getObject("test-bucket", FileConstants.DYNAMIC_FORM_PREFIX + "df-1", 6L, 4L))
                .thenReturn(new ByteArrayInputStream("6789".getBytes(StandardCharsets.UTF_8)));
        fileService.downloadDynamicForm("df-1", suffixReq, suffixResp);
        assertThat(suffixResp.getStatus()).isEqualTo(206);
        assertThat(suffixResp.getContentAsString()).isEqualTo("6789");

        // Agent 文件 Base64 / Info / 本地落盘
        FileInfoDO agentDo = new FileInfoDO();
        agentDo.setId("ag-1");
        agentDo.setFilename("agent.txt");
        agentDo.setParentId(FileConstants.AGENT_FILE_PREFIX);
        agentDo.setSize(5L);
        when(fileInfoMapper.selectOne(any())).thenReturn(agentDo);
        when(s3Service.getBase64("test-bucket", FileConstants.AGENT_FILE_PREFIX + "ag-1")).thenReturn("data:text/plain;base64,aGVsbG8=");
        when(s3Service.getBase64WithoutMimeType("test-bucket", FileConstants.AGENT_FILE_PREFIX + "ag-1")).thenReturn("aGVsbG8=");
        when(s3Service.getObject("test-bucket", FileConstants.AGENT_FILE_PREFIX + "ag-1"))
                .thenReturn(new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)));

        assertThat(fileService.getAgentFileBase64("ag-1")).startsWith("data:");
        assertThat(fileService.getAgentFileBase64WithoutMimeType("ag-1")).isEqualTo("aGVsbG8=");
        assertThat(fileService.getAgentFileInfoById("ag-1").getId()).isEqualTo("ag-1");

        String savedPath = fileService.saveLocalAgentFileById("ag-1");
        assertThat(Files.readString(Path.of(savedPath))).isEqualTo("hello");
    }

    @Test
    @DisplayName("上传/建目录/列表/重命名/删除的异常边界（空文件、父目录不存在、文件夹重名、文件不存在）均应准确拦截")
    void fileOperationValidationGuardsShouldRejectInvalidCases() {
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());

        // 空文件拒绝
        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);
        assertThatThrownBy(() -> fileService.upload(emptyFile, FileConstants.ROOT_PARENT_ID))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("上传文件不能为空");

        // 非根父目录不存在 -> upload / createFolder / list 均拒绝
        when(fileInfoMapper.exists(any())).thenReturn(false);
        assertThatThrownBy(() -> fileService.upload(emptyFile, "bad-folder"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("父级文件夹不存在");
        assertThatThrownBy(() -> fileService.createFolder("子目录", "bad-folder"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("父级文件夹不存在");
        assertThatThrownBy(() -> fileService.list("bad-folder"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("父级文件夹不存在");

        // rename 空名、文件不存在、文件夹重名冲突
        assertThatThrownBy(() -> fileService.rename("f-1", "   "))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("名称不能为空");

        when(fileInfoMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> fileService.rename("missing", "new.txt"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("文件不存在");
        assertThatThrownBy(() -> fileService.delete("missing"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("文件不存在");

        FileInfoDO folder = new FileInfoDO();
        folder.setId("dir-1");
        folder.setUserId(1001);
        folder.setParentId(FileConstants.ROOT_PARENT_ID);
        folder.setFilename("旧目录");
        folder.setType(FileTypeEnum.FOLDER.getCode());
        when(fileInfoMapper.selectOne(any())).thenReturn(folder);
        when(fileInfoMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> fileService.rename("dir-1", "已存在目录"))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("当前目录下已存在同名文件夹");
    }

    @Test
    @DisplayName("下载 Range 开放区间、畸形 Range、动态表单/Agent/空 userId 头像缺失均应正确响应")
    void rangeEdgeCasesAndMissingDownloadsShouldBehaveCorrectly() throws Exception {
        // 空 userId 下载头像 -> 404
        MockHttpServletResponse nullAvatarResp = new MockHttpServletResponse();
        fileService.downloadAvatar(null, nullAvatarResp);
        assertThat(nullAvatarResp.getStatus()).isEqualTo(404);

        // 动态表单 / Agent 文件缺失 -> 404
        when(fileInfoMapper.selectById("missing")).thenReturn(null);
        MockHttpServletResponse formMissingResp = new MockHttpServletResponse();
        fileService.downloadDynamicForm("missing", new MockHttpServletRequest(), formMissingResp);
        assertThat(formMissingResp.getStatus()).isEqualTo(404);

        MockHttpServletResponse agentMissingResp = new MockHttpServletResponse();
        fileService.downloadAgentFile("missing", new MockHttpServletRequest(), agentMissingResp);
        assertThat(agentMissingResp.getStatus()).isEqualTo(404);

        // 准备 10 字节文件测试开放区间 bytes=5- 与畸形 Range bytes=abc-def
        FileInfoDO file = new FileInfoDO();
        file.setId("ag-10");
        file.setFilename("test.txt");
        file.setSize(10L);
        file.setContentType("text/plain");
        when(fileInfoMapper.selectById("ag-10")).thenReturn(file);

        MockHttpServletRequest openRangeReq = new MockHttpServletRequest();
        openRangeReq.addHeader(HttpHeaders.RANGE, "bytes=5-");
        MockHttpServletResponse openRangeResp = new MockHttpServletResponse();
        when(s3Service.getObject("test-bucket", FileConstants.AGENT_FILE_PREFIX + "ag-10", 5L, 5L))
                .thenReturn(new ByteArrayInputStream("56789".getBytes(StandardCharsets.UTF_8)));

        fileService.downloadAgentFile("ag-10", openRangeReq, openRangeResp);

        assertThat(openRangeResp.getStatus()).isEqualTo(206);
        assertThat(openRangeResp.getHeader(HttpHeaders.CONTENT_RANGE)).isEqualTo("bytes 5-9/10");
        assertThat(openRangeResp.getContentAsString()).isEqualTo("56789");

        MockHttpServletRequest badRangeReq = new MockHttpServletRequest();
        badRangeReq.addHeader(HttpHeaders.RANGE, "bytes=abc-def");
        MockHttpServletResponse badRangeResp = new MockHttpServletResponse();

        fileService.downloadAgentFile("ag-10", badRangeReq, badRangeResp);
        assertThat(badRangeResp.getStatus()).isEqualTo(416);
    }

}
