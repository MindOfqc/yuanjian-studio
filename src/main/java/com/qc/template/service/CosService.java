package com.qc.template.service;

import com.qc.template.model.dto.image.ImageData;

import java.io.File;

/**
 * 腾讯云 COS 服务
 *
 * @author <a href="https://codefather.cn">编程导航学习圈</a>
 */
public interface CosService {

    /**
     * 上传 ImageData 到 COS（统一入口）。
     * 根据数据类型自动选择上传方式。
     *
     * @param imageData 图片数据对象
     * @param folder    文件夹
     * @return COS 图片 URL，上传失败返回 null
     */
    String uploadImageData(ImageData imageData, String folder);

    /**
     * 上传字节数据到 COS
     *
     * @param bytes    图片字节数据
     * @param mimeType MIME 类型
     * @param folder   文件夹
     * @return COS 图片 URL
     */
    String uploadBytes(byte[] bytes, String mimeType, String folder);

    /**
     * 从外部 URL 下载并上传到 COS
     *
     * @param imageUrl 外部图片 URL
     * @param folder   文件夹
     * @return COS 图片 URL
     */
    String uploadFromUrl(String imageUrl, String folder);

    /**
     * 从 base64 data URL 解码并上传到 COS
     *
     * @param imageData ImageData 对象（包含 data URL）
     * @param folder    文件夹
     * @return COS 图片 URL
     */
    String uploadFromDataUrl(ImageData imageData, String folder);

    /**
     * 上传图片到 COS（兼容旧接口）。
     *
     * @param imageUrl 图片 URL
     * @param folder   文件夹
     * @return COS 图片 URL
     */
    String uploadImage(String imageUrl, String folder);

    /**
     * 直接使用图片 URL（不上传到 COS）。
     *
     * @param imageUrl 图片 URL
     * @return 图片 URL
     * @deprecated 使用 uploadImageData() 替代
     */
    @Deprecated
    String useDirectUrl(String imageUrl);

    /**
     * 上传文件到 COS
     *
     * @param file   文件对象
     * @param folder 文件夹
     * @return COS 文件 URL
     */
    String uploadFile(File file, String folder);
}
