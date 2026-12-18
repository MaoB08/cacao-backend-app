package com.cacaoscan.backend.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MiniaturasTest {

    @TempDir
    Path dir;

    /** Foto con la mitad izquierda roja y la derecha azul, con la orientación EXIF indicada. */
    private Path foto(int ancho, int alto, int orientacion) throws IOException {
        BufferedImage img = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, ancho / 2, alto);
        g.setColor(Color.BLUE);
        g.fillRect(ancho / 2, 0, ancho - ancho / 2, alto);
        g.dispose();
        ByteArrayOutputStream jpg = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", jpg);
        byte[] exif = {(byte) 0xFF, (byte) 0xE1, 0, 34, 'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientacion, 0, 0, 0, 0, 0, 0};
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpg.toByteArray(), 0, 2);
        out.write(exif);
        out.write(jpg.toByteArray(), 2, jpg.size() - 2);
        Path f = dir.resolve(ancho + "x" + alto + "_" + orientacion + ".jpg");
        Files.write(f, out.toByteArray());
        return f;
    }

    private BufferedImage miniatura(Path foto) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(Miniaturas.leer(foto, dir.resolve("miniaturas"))));
    }

    private boolean esRojo(BufferedImage img, int x, int y) {
        Color c = new Color(img.getRGB(x, y));
        return c.getRed() > 150 && c.getBlue() < 100;
    }

    @Test
    void reduceYConservaLaCopia() throws IOException {
        Path original = foto(3000, 2000, 1);
        BufferedImage m = miniatura(original);
        assertEquals(480, m.getWidth());
        assertEquals(320, m.getHeight());
        assertTrue(esRojo(m, 10, 160));

        // La segunda vez sale de la copia, sin volver a procesar el original
        Files.write(original, new byte[]{1});
        assertEquals(480, miniatura(original).getWidth());
    }

    @Test
    void aplicaLaOrientacionDelTelefono() throws IOException {
        // 6 = girar a la derecha: la izquierda pasa arriba
        BufferedImage derecha = miniatura(foto(3000, 2000, 6));
        assertEquals(320, derecha.getWidth());
        assertEquals(480, derecha.getHeight());
        assertTrue(esRojo(derecha, 160, 10));
        assertFalse(esRojo(derecha, 160, 470));

        // 8 = girar a la izquierda: la izquierda pasa abajo
        BufferedImage izquierda = miniatura(foto(3000, 2000, 8));
        assertTrue(esRojo(izquierda, 160, 470));

        // 3 = de cabeza: la izquierda pasa a la derecha
        assertTrue(esRojo(miniatura(foto(3000, 2000, 3)), 470, 160));
    }

    @Test
    void siNoSePuedeReducirDevuelveElOriginal() throws IOException {
        Path pequena = foto(200, 100, 1);
        assertArrayEquals(Files.readAllBytes(pequena), Miniaturas.leer(pequena, dir.resolve("miniaturas")));

        Path noEsImagen = dir.resolve("foto.webp");
        Files.write(noEsImagen, new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0});
        assertArrayEquals(Files.readAllBytes(noEsImagen), Miniaturas.leer(noEsImagen, dir.resolve("miniaturas")));
    }
}
