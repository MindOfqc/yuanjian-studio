package com.qc.template.service.impl;

import com.qc.template.service.CosService;
import com.qc.template.service.ImageSearchService;

import com.qc.template.model.dto.image.ImageRequest;
import com.qc.template.model.enums.ImageMethodEnum;
import com.qc.template.service.impl.ImageCacheService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ImageCacheIntegrationTest {
    @Test
    void cacheHitReturnsCosUrlWithoutCallingProviderOrUploadingAgain() {
        ImageSearchService provider = mock(ImageSearchService.class);
        CosService cos = mock(CosService.class);
        ImageCacheService cache = mock(ImageCacheService.class);
        when(provider.getMethod()).thenReturn(ImageMethodEnum.IMAGE_2);
        ImageServiceStrategy strategy = new ImageServiceStrategy(List.of(provider), cos);
        strategy.init();
        ReflectionTestUtils.setField(strategy, "imageCacheService", cache);
        ImageRequest request = ImageRequest.builder().prompt("a mountain").build();
        when(cache.key(ImageMethodEnum.IMAGE_2, request)).thenReturn("cache-key");
        when(cache.get("cache-key")).thenReturn("https://example.com/cached.png");
        ImageServiceStrategy.ImageResult result = strategy.getImageAndUpload("IMAGE_2", request);
        assertEquals("https://example.com/cached.png", result.getUrl());
        verify(provider, never()).getImageData(any());
        verifyNoInteractions(cos);
    }
}
