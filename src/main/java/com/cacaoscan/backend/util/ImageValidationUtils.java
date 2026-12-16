package com.cacaoscan.backend.util;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Set;

/**
 * Utilidad compartida para validar imágenes reales mediante firma binaria (Magic Bytes)
 * y verificación estructural/decodificación antes de almacenarlas o procesarlas.
 */
public final class ImageValidationUtils {

    public static final long MAX_IMAGE_SIZE_BYTES = 5L * 1024 * 1024; // 5 MB (alineado con spring.servlet.multipart)
    public static final Set<String> ALLOWED_IMAGE_MIME_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp"
    );

    private ImageValidationUtils() {
    }

    /**
     * Detecta el tipo MIME real de una imagen a partir de sus bytes de cabecera.
     * Devuelve null si la firma no corresponde a JPEG, PNG o WebP.
     */
    public static String detectImageType(byte[] bytes) {
        if (bytes == null || bytes.length < 8) {
            return null;
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if ((bytes[0] & 0xFF) == 0x89
                && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                && (bytes[4] & 0xFF) == 0x0D && (bytes[5] & 0xFF) == 0x0A
                && (bytes[6] & 0xFF) == 0x1A && (bytes[7] & 0xFF) == 0x0A) {
            return "image/png";
        }
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    /**
     * Verifica que el archivo no solo posea magic bytes válidos sino que pueda decodificarse
     * como una imagen real (para JPEG/PNG vía ImageIO) o contenga un chunk WebP válido.
     */
    public static boolean isDecodableImage(byte[] bytes, String detectedMime) {
        if (bytes == null || detectedMime == null) {
            return false;
        }
        if ("image/webp".equals(detectedMime)) {
            if (bytes.length < 20) {
                return false;
            }
            // Verificar chunk VP8 / VP8L / VP8X después del encabezado RIFF....WEBP
            return bytes[12] == 'V' && bytes[13] == 'P' && bytes[14] == '8';
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            return image != null && image.getWidth() > 0 && image.getHeight() > 0;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Normaliza image/jpg -> image/jpeg y retorna extensión segura derivada del tipo detectado.
     */
    public static String getSafeExtension(String mimeType) {
        if ("image/png".equalsIgnoreCase(mimeType)) {
            return ".png";
        }
        if ("image/webp".equalsIgnoreCase(mimeType)) {
            return ".webp";
        }
        return ".jpg";
    }
}
