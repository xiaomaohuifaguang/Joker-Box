package com.cat.common.s3;

import com.cat.common.s3.config.S3AutoConfiguration;
import com.cat.common.s3.impl.AwsS3Service;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.http.SdkHttpResponse;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * cat-common-s3 自动装配与 AwsS3Service L1 单元测试
 */
@DisplayName("cat-common-s3 单元测试")
class S3CommonTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(S3AutoConfiguration.class));

    @Test
    @DisplayName("S3AutoConfiguration 应支持关闭、缺少 endpoint 快速失败及正常装配")
    void autoConfigurationShouldRespectEnabledAndValidateEndpoint() {
        contextRunner
                .withPropertyValues("cat.s3.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(S3Client.class);
                    assertThat(context).doesNotHaveBean(S3Service.class);
                });

        contextRunner
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().isInstanceOf(IllegalStateException.class));

        contextRunner
                .withPropertyValues(
                        "cat.s3.endpoint=http://localhost:9000",
                        "cat.s3.access-key=ak",
                        "cat.s3.secret-key=sk",
                        "cat.s3.bucket-name=demo"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(S3Client.class);
                    assertThat(context).hasSingleBean(S3Service.class);
                });
    }

    @Test
    @DisplayName("桶与对象存在性检查应将 404/NoSuch 视为 false，其他 5xx 异常上抛")
    void bucketAndObjectExistsChecksShouldHandle404AndErrors() {
        S3Client client = mock(S3Client.class);
        AwsS3Service service = new AwsS3Service(client);

        HeadBucketResponse okBucket = (HeadBucketResponse) HeadBucketResponse.builder()
                .sdkHttpResponse(SdkHttpResponse.builder().statusCode(200).build())
                .build();
        when(client.headBucket(any(HeadBucketRequest.class)))
                .thenReturn(okBucket)
                .thenThrow(NoSuchBucketException.builder().message("missing").build())
                .thenThrow(S3Exception.builder().statusCode(404).message("404").build())
                .thenThrow(S3Exception.builder().statusCode(500).message("500").build());

        assertThat(service.isExists("b1")).isTrue();
        assertThat(service.isExists("b2")).isFalse();
        assertThat(service.isExists("b3")).isFalse();
        assertThatThrownBy(() -> service.isExists("b4")).isInstanceOf(RuntimeException.class);

        HeadObjectResponse okObj = (HeadObjectResponse) HeadObjectResponse.builder()
                .sdkHttpResponse(SdkHttpResponse.builder().statusCode(200).build())
                .build();
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenReturn(okObj)
                .thenThrow(NoSuchKeyException.builder().message("missing").build())
                .thenThrow(S3Exception.builder().statusCode(404).message("404").build())
                .thenThrow(S3Exception.builder().statusCode(500).message("500").build());

        assertThat(service.existsObject("b", "k1")).isTrue();
        assertThat(service.existsObject("b", "k2")).isFalse();
        assertThat(service.existsObject("b", "k3")).isFalse();
        assertThatThrownBy(() -> service.existsObject("b", "k4")).isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("桶创建/清空删除、文件上传下载、Range 分片读取与 Base64 转换应正确执行")
    void bucketAndObjectOperationsShouldWork(@TempDir Path tempDir) throws Exception {
        S3Client client = mock(S3Client.class);
        AwsS3Service service = new AwsS3Service(client);

        // createBucket 忽略 BucketAlreadyOwnedByYouException
        when(client.createBucket(any(CreateBucketRequest.class)))
                .thenThrow(BucketAlreadyOwnedByYouException.builder().message("owned").build());
        service.createBucket("b");

        // removeBucket 先分页清空对象再删桶
        ListObjectsV2Response page = ListObjectsV2Response.builder()
                .contents(S3Object.builder().key("a.txt").build())
                .build();
        ListObjectsV2Iterable iterable = mock(ListObjectsV2Iterable.class);
        when(iterable.iterator()).thenReturn(List.of(page).iterator());
        when(client.listObjectsV2Paginator(any(ListObjectsV2Request.class))).thenReturn(iterable);
        service.removeBucket("b");
        verify(client).deleteObject(any(DeleteObjectRequest.class));
        verify(client).deleteBucket(any(DeleteBucketRequest.class));

        // putObject 两种重载 & uploadObject
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().eTag("etag-1").build());
        byte[] data = "hello-s3".getBytes(StandardCharsets.UTF_8);
        assertThat(service.putObject("b", "k1", new ByteArrayInputStream(data), data.length, "text/plain"))
                .isEqualTo("etag-1");
        assertThat(service.putObject("b", "k2", new ByteArrayInputStream(data), "text/plain"))
                .isEqualTo("etag-1");

        Path uploadFile = tempDir.resolve("upload.txt");
        Files.write(uploadFile, data);
        service.uploadObject("b", "k3", uploadFile.toString(), "text/plain");

        // downloadObject & getBase64
        when(client.getObject(any(GetObjectRequest.class))).thenAnswer(inv -> {
            GetObjectResponse resp = GetObjectResponse.builder().contentType("image/png").build();
            return new ResponseInputStream<>(resp, AbortableInputStream.create(new ByteArrayInputStream(data)));
        });
        Path downloadFile = tempDir.resolve("nested/down.txt");
        service.downloadObject("b", "k1", downloadFile.toString());
        assertThat(Files.readString(downloadFile)).isEqualTo("hello-s3");

        String expectedB64 = Base64.getEncoder().encodeToString(data);
        assertThat(service.getBase64("b", "k1")).isEqualTo("data:image/png;base64," + expectedB64);
        assertThat(service.getBase64WithoutMimeType("b", "k1")).isEqualTo(expectedB64);

        // contentType 缺失时应兜底为 application/octet-stream，且完整 getObject 可正常读取
        when(client.getObject(any(GetObjectRequest.class))).thenAnswer(inv -> {
            GetObjectResponse resp = GetObjectResponse.builder().build();
            return new ResponseInputStream<>(resp, AbortableInputStream.create(new ByteArrayInputStream(data)));
        });
        assertThat(service.getBase64("b", "k1")).isEqualTo("data:application/octet-stream;base64," + expectedB64);
        try (var fullStream = service.getObject("b", "k1")) {
            assertThat(fullStream.readAllBytes()).isEqualTo(data);
        }

        // Range 分片读取应拼出准确的 bytes=start-end
        service.getObject("b", "k1", 10L, 5L);
        ArgumentCaptor<GetObjectRequest> getCaptor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(client, org.mockito.Mockito.atLeastOnce()).getObject(getCaptor.capture());
        assertThat(getCaptor.getValue().range()).isEqualTo("bytes=10-14");

        service.removeObject("b", "k1");
        ArgumentCaptor<DeleteObjectRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(client, org.mockito.Mockito.atLeast(2)).deleteObject(deleteCaptor.capture());
        assertThat(deleteCaptor.getValue().bucket()).isEqualTo("b");
        assertThat(deleteCaptor.getValue().key()).isEqualTo("k1");
    }

}
