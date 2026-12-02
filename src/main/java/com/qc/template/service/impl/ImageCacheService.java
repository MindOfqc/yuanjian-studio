package com.qc.template.service.impl;

import com.google.gson.Gson;
import com.qc.template.model.dto.image.ImageRequest;
import com.qc.template.model.enums.ImageMethodEnum;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

/** Cache successful, reusable COS images without blocking generation when Redis is unavailable. */
@Service
@Slf4j
@RequiredArgsConstructor
public class ImageCacheService {
    private static final Duration TTL = Duration.ofDays(30);
    private final StringRedisTemplate redis;
    private final Gson gson = new Gson();

    public String key(ImageMethodEnum method, ImageRequest request) {
        if (method == null || method.isFallback() || request == null ||
                (request.getSourceImageUrl() != null && !request.getSourceImageUrl().isBlank())) {
            return null;
        }
        String param = request.getEffectiveParam(method.isAiGenerated());
        if (param == null || param.isBlank()) return null;
        param = param.trim();
        if (!method.isAiGenerated()) param = param.toLowerCase(Locale.ROOT);
        String input = gson.toJson(Arrays.asList(method.getValue(), param, request.getType(),
                request.getAspectRatio(), request.getStyle()));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return "image:cache:v1:" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public String get(String key) {
        if (key == null) return null;
        try {
            String url = redis.opsForValue().get(key);
            return url == null || url.isBlank() ? null : url;
        } catch (Exception e) {
            log.warn("图片缓存读取失败，继续生成: {}", e.getMessage());
            return null;
        }
    }

    public void put(String key, String url) {
        if (key == null || url == null || url.isBlank()) return;
        try {
            redis.opsForValue().set(key, url, TTL);
        } catch (Exception e) {
            log.warn("图片缓存写入失败: {}", e.getMessage());
        }
    }
}
