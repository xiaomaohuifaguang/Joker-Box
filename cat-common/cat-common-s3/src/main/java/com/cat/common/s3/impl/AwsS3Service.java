package com.cat.common.s3.impl;

import com.cat.common.s3.S3Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Base64;

/**
 * 基于 AWS SDK for Java v2 的 S3 协议实现
 */
public class AwsS3Service implements S3Service {

    private static final Logger log = LoggerFactory.getLogger(AwsS3Service.class);

    private final S3Client s3Client;

    public AwsS3Service(S3Client s3Client) {
        this.s3Client = s3Client;
    }

    @Override
    public boolean isExists(String bucketName) {
        try {
            HeadBucketResponse response = s3Client.headBucket(
                    HeadBucketRequest.builder().bucket(bucketName).build());
            return response.sdkHttpResponse().isSuccessful();
        } catch (NoSuchBucketException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw new RuntimeException(e);
        }
    }

    @Override
    public void createBucket(String bucketName) {
        try {
            s3Client.createBucket(CreateBucketRequest.builder().bucket(bucketName).build());
        } catch (BucketAlreadyOwnedByYouException e) {
            log.warn("Bucket [{}] already exists and is owned by you.", bucketName);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void removeBucket(String bucketName) {
        try {
            ListObjectsV2Iterable pages = s3Client.listObjectsV2Paginator(
                    ListObjectsV2Request.builder().bucket(bucketName).build());
            for (ListObjectsV2Response page : pages) {
                if (page.contents() == null || page.contents().isEmpty()) {
                    continue;
                }
                for (S3Object obj : page.contents()) {
                    s3Client.deleteObject(DeleteObjectRequest.builder()
                            .bucket(bucketName)
                            .key(obj.key())
                            .build());
                }
            }
            s3Client.deleteBucket(DeleteBucketRequest.builder().bucket(bucketName).build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public boolean existsObject(String bucketName, String object) {
        try {
            HeadObjectResponse response = s3Client.headObject(
                    HeadObjectRequest.builder().bucket(bucketName).key(object).build());
            return response.sdkHttpResponse().isSuccessful();
        } catch (NoSuchKeyException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw new RuntimeException(e);
        }
    }

    @Override
    public void uploadObject(String bucketName, String object, String uploadFilePath, String contentType) {
        try {
            Path filePath = Paths.get(uploadFilePath);
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucketName)
                            .key(object)
                            .contentType(contentType)
                            .build(),
                    RequestBody.fromFile(filePath));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void downloadObject(String bucketName, String object, String downloadFilePath) {
        try (ResponseInputStream<GetObjectResponse> is = s3Client.getObject(
                GetObjectRequest.builder().bucket(bucketName).key(object).build())) {
            Path target = Paths.get(downloadFilePath);
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.copy(is, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public String putObject(String bucketName, String object, InputStream inputStream, long contentLength, String contentType) {
        try {
            PutObjectResponse response = s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucketName)
                            .key(object)
                            .contentType(contentType)
                            .build(),
                    RequestBody.fromInputStream(inputStream, contentLength));
            return response.eTag();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public String putObject(String bucketName, String object, InputStream inputStream, String contentType) {
        try {
            byte[] bytes = inputStream.readAllBytes();
            PutObjectResponse response = s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucketName)
                            .key(object)
                            .contentType(contentType)
                            .build(),
                    RequestBody.fromBytes(bytes));
            return response.eTag();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public InputStream getObject(String bucketName, String object) {
        try {
            return s3Client.getObject(
                    GetObjectRequest.builder().bucket(bucketName).key(object).build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public InputStream getObject(String bucketName, String object, long offset, long length) {
        try {
            return s3Client.getObject(
                    GetObjectRequest.builder()
                            .bucket(bucketName)
                            .key(object)
                            .range("bytes=" + offset + "-" + (offset + length - 1))
                            .build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void removeObject(String bucketName, String object) {
        try {
            s3Client.deleteObject(
                    DeleteObjectRequest.builder().bucket(bucketName).key(object).build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public String getBase64(String bucketName, String object) {
        try (ResponseInputStream<GetObjectResponse> response = s3Client.getObject(
                GetObjectRequest.builder().bucket(bucketName).key(object).build())) {
            String mimeType = response.response().contentType();
            if (mimeType == null || mimeType.isEmpty()) {
                mimeType = "application/octet-stream";
            }
            byte[] fileBytes = response.readAllBytes();
            return "data:" + mimeType + ";base64,"
                    + Base64.getEncoder().encodeToString(fileBytes);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public String getBase64WithoutMimeType(String bucketName, String object) {
        try (ResponseInputStream<GetObjectResponse> response = s3Client.getObject(
                GetObjectRequest.builder().bucket(bucketName).key(object).build())) {
            byte[] fileBytes = response.readAllBytes();
            return Base64.getEncoder().encodeToString(fileBytes);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

}
