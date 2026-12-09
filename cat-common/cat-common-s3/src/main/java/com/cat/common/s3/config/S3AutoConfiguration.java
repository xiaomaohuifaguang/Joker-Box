package com.cat.common.s3.config;

import com.cat.common.s3.S3Service;
import com.cat.common.s3.impl.AwsS3Service;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.net.URI;

/**
 * S3 对象存储自动配置
 */
@AutoConfiguration
@ConditionalOnClass(S3Client.class)
@EnableConfigurationProperties(S3Properties.class)
@ConditionalOnProperty(prefix = "cat.s3", name = "enabled", havingValue = "true", matchIfMissing = true)
public class S3AutoConfiguration {

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public S3Client s3Client(S3Properties properties) {
        if (!StringUtils.hasText(properties.getEndpoint())) {
            throw new IllegalStateException("cat.s3.endpoint 不能为空，请检查 S3 配置或设置 cat.s3.enabled=false");
        }
        return S3Client.builder()
                .endpointOverride(URI.create(properties.getEndpoint().trim()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(properties.getAccessKey(), properties.getSecretKey())))
                .region(Region.of(properties.getRegion()))
                .forcePathStyle(properties.isPathStyleAccess())
                .build();
    }

    @Bean
    @ConditionalOnMissingBean(S3Service.class)
    public S3Service s3Service(S3Client s3Client) {
        return new AwsS3Service(s3Client);
    }

}
