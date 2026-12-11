package com.moonshot.urlshortener.qr;

import java.util.Map;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.springframework.stereotype.Component;

/**
 * Renders a QR code as a compact SVG. Each run of dark modules in a row becomes
 * one path segment, so a typical short-URL code is a few KB and scales to any
 * print size without a raster library.
 */
@Component
public class QrCodeRenderer {

    private static final int QUIET_ZONE = 4;

    public String svg(String content) {
        BitMatrix matrix;
        try {
            matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                            EncodeHintType.MARGIN, 0));
        } catch (WriterException ex) {
            throw new IllegalStateException("Could not encode QR code", ex);
        }

        int size = matrix.getWidth();
        int view = size + QUIET_ZONE * 2;
        StringBuilder path = new StringBuilder(size * size / 2);
        for (int y = 0; y < size; y++) {
            int x = 0;
            while (x < size) {
                if (!matrix.get(x, y)) {
                    x++;
                    continue;
                }
                int start = x;
                while (x < size && matrix.get(x, y)) {
                    x++;
                }
                path.append('M').append(start + QUIET_ZONE).append(' ').append(y + QUIET_ZONE)
                        .append('h').append(x - start).append("v1h-").append(x - start).append('z');
            }
        }

        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + view + ' ' + view
                + "\" shape-rendering=\"crispEdges\">"
                + "<rect width=\"" + view + "\" height=\"" + view + "\" fill=\"#ffffff\"/>"
                + "<path fill=\"#000000\" d=\"" + path + "\"/></svg>";
    }
}
