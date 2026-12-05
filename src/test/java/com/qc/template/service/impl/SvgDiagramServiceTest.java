package com.qc.template.service.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SvgDiagramServiceTest {

    @Test
    void tightensViewBoxWhenDiagramUsesOnlySmallPartOfCanvas() {
        String svg = """
                <svg viewBox="0 0 800 600">
                  <rect width="800" height="600" fill="#fff"/>
                  <circle cx="400" cy="300" r="50"/>
                  <text x="350" y="220" font-size="24">中心节点</text>
                </svg>
                """;

        String normalized = SvgDiagramService.normalizeSvg(svg, 800, 600);

        assertTrue(normalized.contains("preserveAspectRatio=\"xMidYMid meet\""));
        assertTrue(normalized.contains("width=\"800\""));
        assertFalse(normalized.contains("viewBox=\"0 0 800 600\""));
    }

    @Test
    void rejectsUnsafeSvgElements() {
        String svg = "<svg><script>alert(1)</script><circle cx=\"20\" cy=\"20\" r=\"10\"/></svg>";

        assertThrows(IllegalArgumentException.class, () -> SvgDiagramService.normalizeSvg(svg, 800, 600));
    }

    @Test
    void rejectsLongTextWithoutWrapping() {
        String svg = "<svg viewBox=\"0 0 800 600\"><text x=\"100\" y=\"100\" font-size=\"20\">This is a very long node label without wrapping</text></svg>";

        assertThrows(IllegalArgumentException.class, () -> SvgDiagramService.normalizeSvg(svg, 800, 600));
    }

    @Test
    void rejectsTextOutsideViewBox() {
        String svg = "<svg viewBox=\"0 0 800 600\"><text x=\"40\" y=\"-10\" font-size=\"20\">越界</text></svg>";

        assertThrows(IllegalArgumentException.class, () -> SvgDiagramService.normalizeSvg(svg, 800, 600));
    }

    @Test
    void rejectsOverlappingTextLabels() {
        String svg = """
                <svg viewBox="0 0 800 600">
                  <text x="400" y="300" text-anchor="middle" font-size="24">中心节点</text>
                  <text x="400" y="305" text-anchor="middle" font-size="24">重复标签</text>
                </svg>
                """;

        assertThrows(IllegalArgumentException.class, () -> SvgDiagramService.normalizeSvg(svg, 800, 600));
    }
    @Test
    void rejectsOverlyDenseText() {
        StringBuilder svg = new StringBuilder("<svg viewBox=\"0 0 800 600\">");
        for (int i = 0; i < 15; i++) {
            svg.append("<text x=\"50\" y=\"").append(40 + i * 30).append("\">label</text>");
        }
        svg.append("</svg>");

        assertThrows(IllegalArgumentException.class, () -> SvgDiagramService.normalizeSvg(svg.toString(), 800, 600));
    }
}
