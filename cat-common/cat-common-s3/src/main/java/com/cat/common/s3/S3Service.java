package com.cat.common.s3;

import java.io.InputStream;

/**
 * 统一对象存储服务接口（屏蔽底层 S3 SDK，便于后续替换实现）
 */
public interface S3Service {

    /**
     * 判断 bucket 是否存在
     */
    boolean isExists(String bucketName);

    /**
     * 创建 bucket
     */
    void createBucket(String bucketName);

    /**
     * 删除 bucket（会先清空桶内所有对象）
     */
    void removeBucket(String bucketName);

    /**
     * 判断对象是否存在
     */
    boolean existsObject(String bucketName, String object);

    /**
     * 上传本地文件
     *
     * @param bucketName     桶名
     * @param object         对象唯一名称
     * @param uploadFilePath 本地文件路径
     * @param contentType    MIME 类型
     */
    void uploadObject(String bucketName, String object, String uploadFilePath, String contentType);

    /**
     * 下载对象到本地文件
     */
    void downloadObject(String bucketName, String object, String downloadFilePath);

    /**
     * 流上传（推荐用于大文件，需提供准确字节长度）
     *
     * @return eTag
     */
    String putObject(String bucketName, String object, InputStream inputStream, long contentLength, String contentType);

    /**
     * 流上传（便捷方法，适合中小文件，内部读取完整字节数组确定长度）
     *
     * @return eTag
     */
    String putObject(String bucketName, String object, InputStream inputStream, String contentType);

    /**
     * 获取对象流（调用方负责关闭流）
     */
    InputStream getObject(String bucketName, String object);

    /**
     * 分段获取对象流（从 offset 开始读取 length 字节，调用方负责关闭流）
     */
    InputStream getObject(String bucketName, String object, long offset, long length);

    /**
     * 删除对象
     */
    void removeObject(String bucketName, String object);

    /**
     * 获取对象的 Base64（带 dataURI 前缀，可直接用于 &lt;img src=...&gt;）
     */
    String getBase64(String bucketName, String object);

    /**
     * 获取对象的 Base64（不带 mimeType 前缀）
     */
    String getBase64WithoutMimeType(String bucketName, String object);

}
