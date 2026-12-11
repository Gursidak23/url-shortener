package com.moonshot.urlshortener.qr;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QrCodeRendererTest {

    @Test
    void rendersSquareSvgWithQuietZone() {
        String svg = new QrCodeRenderer().svg("http://localhost:8080/1000000");

        assertThat(svg).startsWith("<svg").endsWith("</svg>");
        // Square viewBox; QR sizes are 21 + 4k modules, plus a 4-module quiet zone per side.
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("viewBox=\"0 0 (\\d+) (\\d+)\"").matcher(svg);
        assertThat(m.find()).isTrue();
        assertThat(m.group(1)).isEqualTo(m.group(2));
        assertThat((Integer.parseInt(m.group(1)) - 8 - 21) % 4).isZero();
        // The first dark module sits just inside the quiet zone (top-left finder pattern).
        assertThat(svg).contains("d=\"M4 4h7");
    }

    @Test
    void isDeterministic() {
        QrCodeRenderer renderer = new QrCodeRenderer();
        assertThat(renderer.svg("http://x.y/abc")).isEqualTo(renderer.svg("http://x.y/abc"));
    }
}
