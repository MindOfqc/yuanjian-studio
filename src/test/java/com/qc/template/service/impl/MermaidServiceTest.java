package com.qc.template.service.impl;

import com.qc.template.config.MermaidConfig;
import com.qc.template.model.dto.image.ImageData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MermaidServiceTest {

    @Test
    void detectsSizeFlagUsedByCurrentMermaidCli() {
        assertEquals("--size", MermaidService.resolveWidthOption("--size <size> Set the maximum diagram size"));
    }

    @Test
    void detectsLegacyLongWidthFlag() {
        assertEquals("--width", MermaidService.resolveWidthOption("-w, --width <width> Set the diagram width"));
    }

    @Test
    void detectsLegacyShortWidthFlag() {
        assertEquals("-w", MermaidService.resolveWidthOption("Options:\n  -w <width>"));
    }

    @Test
    void omitsWidthFlagWhenCliDoesNotSupportOne() {
        assertNull(MermaidService.resolveWidthOption("Options: -i <input> -o <output>"));
    }

    @Test
    @EnabledIfSystemProperty(named = "mermaid.integration", matches = "true")
    void probesRendererAndGeneratesDiagram() {
        MermaidService service = new MermaidService(new MermaidConfig());

        assertTrue(service.isAvailable());
        ImageData image = service.generateDiagramData("flowchart LR\n  A[Start] --> B[Finish]");

        assertNotNull(image);
        assertEquals("image/svg+xml", image.getMimeType());
        assertTrue(image.getImageBytes().length > 0);
    }
}
