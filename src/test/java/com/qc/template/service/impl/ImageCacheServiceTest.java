package com.qc.template.service.impl;

import com.qc.template.model.dto.image.ImageRequest;
import com.qc.template.model.enums.ImageMethodEnum;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ImageCacheServiceTest {
    @Test
    void keysDistinguishPromptAndImageSettingsAndSkipPrivateImageInput() {
        ImageCacheService cache = new ImageCacheService(mock(StringRedisTemplate.class));
        ImageRequest first = ImageRequest.builder().keywords("cat").prompt("red cat").type("cover").build();
        ImageRequest same = ImageRequest.builder().keywords("cat").prompt("red cat").type("cover").build();
        ImageRequest different = ImageRequest.builder().keywords("cat").prompt("blue cat").type("cover").build();
        assertEquals(cache.key(ImageMethodEnum.IMAGE_2, first), cache.key(ImageMethodEnum.IMAGE_2, same));
        assertNotEquals(cache.key(ImageMethodEnum.IMAGE_2, first), cache.key(ImageMethodEnum.IMAGE_2, different));
        assertNotEquals(cache.key(ImageMethodEnum.IMAGE_2, first), cache.key(ImageMethodEnum.NANO_BANANA, first));
        assertNull(cache.key(ImageMethodEnum.PICSUM, first));
        assertNull(cache.key(ImageMethodEnum.IMAGE_2, ImageRequest.builder().prompt("cat").sourceImageUrl("https://example.com/private.png").build()));
    }

    @Test
    void redisFailureDoesNotBlockImageGeneration() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new IllegalStateException("unavailable"));
        ImageCacheService cache = new ImageCacheService(redis);
        assertNull(cache.get("key"));
        assertDoesNotThrow(() -> cache.put("key", "https://example.com/image"));
    }

    @Test
    void storesSuccessfulUrlWithExpiration() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked") ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        ImageCacheService cache = new ImageCacheService(redis);
        cache.put("key", "https://example.com/image");
        verify(values).set("key", "https://example.com/image", Duration.ofDays(30));
    }
}
