package com.project.quizmasterbackend.support;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class ImageTypeTest {

    static byte[] image(String format) throws Exception {
        BufferedImage img = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    /** A minimal WebP container (VP8X) declaring a 64 x 32 canvas. */
    static byte[] webp() {
        byte[] b = new byte[30];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, b, 0, 4);
        b[4] = 22;
        System.arraycopy("WEBPVP8X".getBytes(StandardCharsets.US_ASCII), 0, b, 8, 8);
        b[16] = 10;
        b[24] = 63;  // width - 1
        b[27] = 31;  // height - 1
        return b;
    }

    @Test
    void pngJpegWebpAreRecognised() throws Exception {
        assertThat(ImageType.detect(image("png"))).contains(ImageType.PNG);
        assertThat(ImageType.detect(image("jpg"))).contains(ImageType.JPEG);
        assertThat(ImageType.detect(webp())).contains(ImageType.WEBP);
    }

    @Test
    void webpSizeIsReadFromTheHeader() {
        assertThat(ImageType.webpSize(webp())).containsExactly(64, 32);
    }

    @Test
    void everythingElseIsRejected() {
        assertThat(ImageType.detect("GIF89a\u0001\u0000\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1))).isEmpty();
        assertThat(ImageType.detect("<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(ImageType.detect("<?xml version=\"1.0\"?><svg/>".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(ImageType.detect("just some text".getBytes(StandardCharsets.UTF_8))).isEmpty();
        // a Windows executable renamed .png
        assertThat(ImageType.detect(new byte[]{'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0})).isEmpty();
        assertThat(ImageType.detect(new byte[0])).isEmpty();
        assertThat(ImageType.detect(null)).isEmpty();
        // RIFF but not WebP (a WAV file)
        assertThat(ImageType.detect("RIFF\u0000\u0000\u0000\u0000WAVEfmt  ".getBytes(StandardCharsets.ISO_8859_1))).isEmpty();
    }

    @Test
    void contentTypeAndExtensionComeFromTheDetectedType() {
        assertThat(ImageType.PNG.contentType()).isEqualTo("image/png");
        assertThat(ImageType.JPEG.extension()).isEqualTo("jpg");
        assertThat(ImageType.WEBP.contentType()).isEqualTo("image/webp");
    }
}
