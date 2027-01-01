package io.github.salmankareem1.redelivery.documents.synthetic;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.util.Random;

/** Ways a page gets worse before it reaches a records reviewer. Deterministic: same seed, same pixels. */
enum HardScan {

    /** An ordinary office scan: slight tilt, soft focus, a few specks. */
    OFFICE(130) {
        @Override
        BufferedImage apply(BufferedImage page, Random r) {
            return noise(tilt(page, (r.nextDouble() - 0.5) * 2, 238), r, 6);
        }
    },
    /** One bit per pixel, with streaks and dropouts. */
    FAX(120) {
        @Override
        BufferedImage apply(BufferedImage page, Random r) {
            BufferedImage out = noise(tilt(page, (r.nextDouble() - 0.5) * 1.6, 255), r, 30);
            int streak = 80 + r.nextInt(out.getWidth() - 160);
            return map(out, (x, y, v) -> x == streak && y % 7 != 0 ? 0 : v < 158 ? 0 : 255);
        }
    },
    /** A copy of a copy: pale text on grey paper, uneven across the page. */
    FADED(120) {
        @Override
        BufferedImage apply(BufferedImage page, Random r) {
            BufferedImage out = tilt(page, (r.nextDouble() - 0.5) * 2, 255);
            double w = out.getWidth();
            return noise(map(out, (x, y, v) -> (int) (212 - (255 - v) * (0.17 + 0.16 * Math.abs(x / w - 0.35)))), r, 9);
        }
    },
    /** Coffee ring, a smear and a dark fold line across the sheet. */
    STAINED(130) {
        @Override
        BufferedImage apply(BufferedImage page, Random r) {
            BufferedImage out = tilt(page, 2.4, 225);
            double cx = out.getWidth() * (0.35 + r.nextDouble() * 0.2);
            double cy = out.getHeight() * 0.36;
            double radius = out.getHeight() * 0.2;
            int fold = (int) (out.getHeight() * 0.42);
            return noise(map(out, (x, y, v) -> {
                double d = Math.hypot(x - cx, y - cy);
                double k = Math.abs(d - radius) < 9 ? 0.55 : d < radius ? 0.84 : 1;
                int f = Math.abs(y - fold);
                return (int) (v * k * (f < 2 ? 0.45 : f < 9 ? 0.8 : 1));
            }), r, 8);
        }
    },
    /** Fed into the scanner sideways. */
    SIDEWAYS(130) {
        @Override
        BufferedImage apply(BufferedImage page, Random r) {
            BufferedImage src = noise(tilt(page, 0.8, 238), r, 6);
            BufferedImage out = new BufferedImage(src.getHeight(), src.getWidth(), BufferedImage.TYPE_BYTE_GRAY);
            for (int y = 0; y < src.getHeight(); y++) {
                for (int x = 0; x < src.getWidth(); x++) {
                    out.getRaster().setSample(src.getHeight() - 1 - y, x, 0, src.getRaster().getSample(x, y, 0));
                }
            }
            return out;
        }
    },
    /** Photographed on a desk at an angle, with a shadow across it. */
    PHOTO(140) {
        @Override
        BufferedImage apply(BufferedImage page, Random r) {
            int w = page.getWidth();
            int h = page.getHeight();
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
            for (int y = 0; y < h; y++) {
                double t = (double) y / h;
                double scale = 0.80 + 0.17 * t;                     // further away at the top
                double sy = (t * 1.12 - 0.05 - 0.07 * t * t) * h;
                for (int x = 0; x < w; x++) {
                    double sx = (x - w * (0.52 - 0.03 * t)) / scale + w / 2.0;
                    double row = sy + (x - w / 2.0) * 0.035;
                    double v = sample(page, sx, row);
                    double light = 0.97 - 0.33 * Math.pow((double) x / w, 2);
                    double shadow = x * 0.55 + y > h * 1.02 ? 0.68 : 1;
                    out.getRaster().setSample(x, y, 0, v < 0 ? 62 : clamp((int) (v * light * shadow)));
                }
            }
            return noise(out, r, 7);
        }
    };

    final int dpi;

    HardScan(int dpi) {
        this.dpi = dpi;
    }

    abstract BufferedImage apply(BufferedImage page, Random random);

    private interface Pixel {
        int at(int x, int y, int v);
    }

    private static BufferedImage map(BufferedImage image, Pixel f) {
        WritableRaster raster = image.getRaster();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                raster.setSample(x, y, 0, clamp(f.at(x, y, raster.getSample(x, y, 0))));
            }
        }
        return image;
    }

    private static BufferedImage noise(BufferedImage image, Random r, double strength) {
        return map(image, (x, y, v) -> (int) (v + r.nextGaussian() * strength));
    }

    private static BufferedImage tilt(BufferedImage src, double degrees, int paper) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = out.createGraphics();
        g.setColor(new java.awt.Color(paper, paper, paper));
        g.fillRect(0, 0, out.getWidth(), out.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.rotate(Math.toRadians(degrees), src.getWidth() / 2.0, src.getHeight() / 2.0);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    /** Bilinear sample, or -1 outside the page. */
    private static double sample(BufferedImage image, double x, double y) {
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        if (x0 < 0 || y0 < 0 || x0 + 1 >= image.getWidth() || y0 + 1 >= image.getHeight()) {
            return -1;
        }
        var raster = image.getRaster();
        double fx = x - x0;
        double fy = y - y0;
        return (raster.getSample(x0, y0, 0) * (1 - fx) + raster.getSample(x0 + 1, y0, 0) * fx) * (1 - fy)
                + (raster.getSample(x0, y0 + 1, 0) * (1 - fx) + raster.getSample(x0 + 1, y0 + 1, 0) * fx) * fy;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
