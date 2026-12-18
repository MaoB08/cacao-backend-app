package com.cacaoscan.backend.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;

/**
 * Versiones pequeñas de las fotos para las listas de la app. Se crean la primera vez que se
 * piden y quedan en disco; se pueden borrar sin perder nada. Quien llama valida el acceso.
 */
public final class Miniaturas {

    /** Lado mayor en píxeles: cubre el recuadro más grande de la app (140 dp) en pantallas 3x. */
    static final int LADO_MAXIMO = 480;

    private static final Logger log = LoggerFactory.getLogger(Miniaturas.class);

    private Miniaturas() {
    }

    /** Miniatura JPEG, o el archivo original si ya es pequeño o no se puede reducir (p. ej. WebP). */
    public static byte[] leer(Path original, Path carpeta) throws IOException {
        Path guardada = carpeta.resolve(original.getFileName() + ".jpg");
        if (Files.exists(guardada)) {
            return Files.readAllBytes(guardada);
        }
        byte[] reducida;
        try {
            reducida = reducir(original);
        } catch (IOException | RuntimeException e) {
            log.warn("No se pudo reducir la foto {}: {}", original.getFileName(), e.getMessage());
            reducida = null;
        }
        if (reducida == null) {
            return Files.readAllBytes(original);
        }
        guardar(reducida, guardada);
        return reducida;
    }

    private static byte[] reducir(Path original) throws IOException {
        try (ImageInputStream entrada = ImageIO.createImageInputStream(original.toFile())) {
            Iterator<ImageReader> lectores = ImageIO.getImageReaders(entrada);
            if (!lectores.hasNext()) {
                return null;
            }
            ImageReader lector = lectores.next();
            try {
                lector.setInput(entrada, true, true);
                int lado = Math.max(lector.getWidth(0), lector.getHeight(0));
                if (lado <= LADO_MAXIMO) {
                    return null;
                }
                // Saltar píxeles al leer evita cargar en memoria la foto completa
                int salto = Math.max(1, lado / (LADO_MAXIMO * 2));
                ImageReadParam opciones = lector.getDefaultReadParam();
                opciones.setSourceSubsampling(salto, salto, 0, 0);
                return aJpeg(escalar(lector.read(0, opciones), orientacion(original)));
            } finally {
                lector.dispose();
            }
        }
    }

    private static BufferedImage escalar(BufferedImage foto, int orientacion) {
        double escala = Math.min(1.0, (double) LADO_MAXIMO / Math.max(foto.getWidth(), foto.getHeight()));
        int ancho = Math.max(1, (int) Math.round(foto.getWidth() * escala));
        int alto = Math.max(1, (int) Math.round(foto.getHeight() * escala));
        boolean girada = orientacion == 6 || orientacion == 8;

        BufferedImage salida = new BufferedImage(girada ? alto : ancho, girada ? ancho : alto, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = salida.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, salida.getWidth(), salida.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        switch (orientacion) {
            case 3 -> g.transform(new AffineTransform(-1, 0, 0, -1, ancho, alto));
            case 6 -> g.transform(new AffineTransform(0, 1, -1, 0, alto, 0));
            case 8 -> g.transform(new AffineTransform(0, -1, 1, 0, 0, ancho));
            default -> { }
        }
        g.drawImage(foto, 0, 0, ancho, alto, null);
        g.dispose();
        return salida;
    }

    private static byte[] aJpeg(BufferedImage imagen) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        return ImageIO.write(imagen, "jpg", salida) ? salida.toByteArray() : null;
    }

    /** Se escribe aparte y se mueve: otra petición nunca lee una miniatura a medias. */
    private static void guardar(byte[] datos, Path destino) {
        Path temporal = null;
        try {
            Files.createDirectories(destino.getParent());
            temporal = Files.createTempFile(destino.getParent(), "nueva", ".tmp");
            Files.write(temporal, datos);
            Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // Sin copia guardada solo se pierde velocidad
            log.warn("No se pudo guardar la miniatura {}: {}", destino.getFileName(), e.getMessage());
            try {
                if (temporal != null) Files.deleteIfExists(temporal);
            } catch (IOException ignored) {
                // Archivo temporal sin importancia
            }
        }
    }

    /**
     * Orientación EXIF (1 = normal). Los teléfonos suelen guardar la foto acostada con esta marca
     * e ImageIO la ignora: sin aplicarla, la miniatura saldría girada.
     */
    static int orientacion(Path archivo) throws IOException {
        byte[] b;
        try (InputStream in = Files.newInputStream(archivo)) {
            b = in.readNBytes(128 * 1024);
        }
        try {
            ByteBuffer datos = ByteBuffer.wrap(b);
            if (datos.getShort(0) != (short) 0xFFD8) return 1;
            int pos = 2;
            while ((b[pos] & 0xFF) == 0xFF && (b[pos + 1] & 0xFF) != 0xDA) {
                int largo = datos.getShort(pos + 2) & 0xFFFF;
                if ((b[pos + 1] & 0xFF) == 0xE1 && datos.getInt(pos + 4) == 0x45786966) { // "Exif"
                    int tiff = pos + 10;
                    datos.order(b[tiff] == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
                    int directorio = tiff + datos.getInt(tiff + 4);
                    int entradas = datos.getShort(directorio) & 0xFFFF;
                    for (int i = 0; i < entradas; i++) {
                        int entrada = directorio + 2 + i * 12;
                        if (datos.getShort(entrada) == 0x0112) return datos.getShort(entrada + 8);
                    }
                    return 1;
                }
                pos += 2 + largo;
            }
        } catch (IndexOutOfBoundsException e) {
            // Metadatos incompletos: se trata como foto sin orientación
        }
        return 1;
    }
}
