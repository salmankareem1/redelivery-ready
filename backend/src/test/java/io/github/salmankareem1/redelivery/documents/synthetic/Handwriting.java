package io.github.salmankareem1.redelivery.documents.synthetic;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.apache.pdfbox.pdmodel.PDPageContentStream;

/**
 * Writes capitals and digits as pen strokes that vary from letter to letter, as a person's do. Our own glyphs, so
 * no handwriting font (and no font licence) is needed and every machine draws the same thing.
 */
final class Handwriting {

    /** Strokes on a 4 x 6 grid, separated by ';'. A stroke starting with '~' is a curve through its points. */
    private static final Map<Character, String> GLYPHS = new HashMap<>();

    static {
        String[] glyphs = {
                "0 ~2,6 0.5,4.5 0.5,1.5 2,0 3.4,1.5 3.4,4.5 2,6", "1 1,4.8 2.2,6 2.2,0",
                "2 ~0.2,4.8 1.5,6 3.6,5 3,3 0,0;0,0 4,0", "3 ~0.3,5.5 2.5,6 3.5,4.6 1.8,3.2;~1.8,3.2 4,2.2 3,0.2 0.2,0.4",
                "4 3,0 3,6 0,2 4,2", "5 3.8,6 0.7,6 0.5,3.4;~0.5,3.4 2.8,3.8 4,2 2.6,0 0.2,0.5",
                "6 ~3.4,5.9 1,4 0.1,1.6 1.8,0 3.8,1.5 2.2,3.2 0.4,2", "7 0,6 4,6 1.3,0",
                "8 ~2,3.2 0.4,4.6 2,6 3.6,4.6 2,3.2 0.1,1.5 2,0 3.9,1.5 2,3.2",
                "9 ~3.8,4.4 2,3 0.3,4.4 2,6 3.8,4.6 3.4,1.5 2.4,0",
                "A 0,0 2,6 4,0;0.8,2.2 3.2,2.2",
                "B 0.3,0 0.3,6;~0.3,6 3.2,5.6 3,3.7 0.3,3.2;~0.3,3.2 3.9,2.6 3.5,0.3 0.3,0",
                "C ~3.8,5 2,6 0.1,3 2,0 3.8,1", "D 0.3,0 0.3,6;~0.3,6 3.4,5 3.8,2.5 2.6,0.4 0.3,0",
                "E 3.8,6 0.3,6 0.3,0 3.8,0;0.3,3.1 3,3.1", "F 3.8,6 0.3,6 0.3,0;0.3,3.1 3,3.1",
                "G ~3.8,5 2,6 0.1,3 2,0 3.8,1.4;3.8,1.4 3.8,2.7 2.3,2.7", "H 0.3,6 0.3,0;3.7,6 3.7,0;0.3,3 3.7,3",
                "I 1,6 3,6;2,6 2,0;1,0 3,0", "J ~3.2,6 3.2,1.4 1.8,0 0.3,1.2", "K 0.3,6 0.3,0;3.7,6 0.3,2.8 3.8,0",
                "L 0.4,6 0.4,0 3.7,0", "M 0,0 0.4,6 2,2.5 3.6,6 4,0", "N 0.3,0 0.3,6 3.7,0 3.7,6",
                "O ~2,6 -0.2,4.6 -0.2,1.4 2,0 4.2,1.4 4.2,4.6 2,6", "P 0.3,0 0.3,6;~0.3,6 3.8,5.4 3.4,3.2 0.3,2.8",
                "Q ~2,6 0,4.5 0,1.5 2,0 4,1.5 4,4.5 2,6;2.6,1.4 4.2,-0.4",
                "R 0.3,0 0.3,6;~0.3,6 3.8,5.4 3.4,3.2 0.3,2.8;1.6,2.9 3.8,0",
                "S ~3.7,5.2 2,6 0.4,4.6 2,3.1 3.8,1.5 2,0 0.2,0.9", "T 0,6 4,6;2,6 2,0",
                "U ~0.3,6 0.3,1.4 2,0 3.7,1.4 3.7,6", "V 0,6 2,0 4,6", "W 0,6 1,0 2,4 3,0 4,6", "X 0,6 4,0;4,6 0,0",
                "Y 0,6 2,3 4,6;2,3 2,0", "Z 0,6 4,6 0,0 4,0;1,3 3,3", "- 0.8,2.8 3.2,2.9", ". 1.8,0 2.1,0.2",
                "/ 0.4,-0.3 3.6,6.3"};
        for (String g : glyphs) {
            GLYPHS.put(g.charAt(0), g.substring(2));
        }
    }

    private Handwriting() {
    }

    static float width(String s, float size) {
        return s.length() * size * 0.62f;
    }

    /** @param size roughly the height of a capital, in points, divided by 0.75 */
    static void write(PDPageContentStream cs, String s, float x, float y, float size, Random random) throws IOException {
        cs.setLineWidth(size * 0.085f);
        cs.setLineCapStyle(1);
        cs.setLineJoinStyle(1);
        float unit = size * 0.75f / 6;
        for (char c : s.toUpperCase().toCharArray()) {
            String glyph = GLYPHS.get(c);
            if (glyph == null && c != ' ') {
                throw new IllegalArgumentException("No handwritten form of '" + c + "'");
            }
            if (glyph != null) {
                float slant = 0.10f + random.nextFloat() * 0.16f;
                float scale = unit * (0.9f + random.nextFloat() * 0.2f);
                float lift = (random.nextFloat() - 0.5f) * size * 0.12f;
                for (String stroke : glyph.split(";")) {
                    draw(cs, stroke, x, y + lift, scale, slant, random);
                }
            }
            x += size * (0.58f + random.nextFloat() * 0.08f);
        }
        cs.setLineCapStyle(0);
        cs.setLineWidth(0.4f);
    }

    private static void draw(PDPageContentStream cs, String stroke, float x, float y, float scale, float slant,
                             Random random) throws IOException {
        boolean curve = stroke.startsWith("~");
        String[] points = (curve ? stroke.substring(1) : stroke).split(" ");
        float[][] p = new float[points.length][2];
        for (int i = 0; i < points.length; i++) {
            String[] xy = points[i].split(",");
            float gx = Float.parseFloat(xy[0]) + (random.nextFloat() - 0.5f) * 0.45f;
            float gy = Float.parseFloat(xy[1]) + (random.nextFloat() - 0.5f) * 0.45f;
            p[i][0] = x + (gx + gy * slant) * scale;
            p[i][1] = y + gy * scale;
        }
        cs.moveTo(p[0][0], p[0][1]);
        for (int i = 1; i < p.length; i++) {
            if (curve) {   // Catmull-Rom spline as Bezier segments
                float[] a = p[Math.max(0, i - 2)];
                float[] b = p[i - 1];
                float[] c = p[i];
                float[] d = p[Math.min(p.length - 1, i + 1)];
                cs.curveTo(b[0] + (c[0] - a[0]) / 6, b[1] + (c[1] - a[1]) / 6,
                        c[0] - (d[0] - b[0]) / 6, c[1] - (d[1] - b[1]) / 6, c[0], c[1]);
            } else {
                cs.lineTo(p[i][0], p[i][1]);
            }
        }
        cs.stroke();
    }
}
