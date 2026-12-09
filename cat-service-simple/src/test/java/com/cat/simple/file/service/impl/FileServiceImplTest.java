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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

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

}
