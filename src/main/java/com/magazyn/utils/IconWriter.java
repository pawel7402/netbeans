
package com.magazyn.utils;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Jednorazowy generator ikon PNG (16x16) do folderu:
 *   src/main/resources/icons/mute.png
 *   src/main/resources/icons/sound.png
 *
 * Uruchom main(), a pliki zostaną utworzone.
 */
public class IconWriter {

    private static BufferedImage createSoundIcon(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // Tło przezroczyste
            g.setComposite(AlphaComposite.Src);

            // Ikona głośnika: zielona
            Color speaker = new Color(46, 204, 113); // zielony
            g.setColor(speaker);

            // Korpus głośnika (trójkąt) + prostokąt
            Polygon p = new Polygon();
            p.addPoint(4, 6);
            p.addPoint(9, 10);
            p.addPoint(9, 2);
            g.fillPolygon(p);
            g.fillRect(2, 6, 3, 4);

            // Fale dźwiękowe (łuki)
            g.setStroke(new BasicStroke(2f));
            g.drawArc(9, 3, 6, 10, -45, 90);    // zewnętrzny łuk
            g.setStroke(new BasicStroke(1.5f));
            g.drawArc(9, 5, 4, 6, -45, 90);     // wewnętrzny łuk
        } finally {
            g.dispose();
        }
        return img;
    }

    private static BufferedImage createMuteIcon(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // Tło przezroczyste
            g.setComposite(AlphaComposite.Src);

            // Głośnik w szarości
            Color speaker = new Color(120, 120, 120);
            g.setColor(speaker);

            Polygon p = new Polygon();
            p.addPoint(4, 6);
            p.addPoint(9, 10);
            p.addPoint(9, 2);
            g.fillPolygon(p);
            g.fillRect(2, 6, 3, 4);

            // Czerwony krzyż "mute"
            g.setColor(new Color(231, 76, 60)); // czerwony
            g.setStroke(new BasicStroke(2f));
            g.drawLine(10, 4, 14, 12);
            g.drawLine(14, 4, 10, 12);
        } finally {
            g.dispose();
        }
        return img;
    }

    private static void writePng(BufferedImage img, File out) throws Exception {
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        System.out.println("Zapisano: " + out.getAbsolutePath());
    }

    public static void main(String[] args) throws Exception {
        File base = new File("src/main/resources/icons");
        writePng(createMuteIcon(16, 16), new File(base, "mute.png"));
        writePng(createSoundIcon(16, 16), new File(base, "sound.png"));
    }
}
