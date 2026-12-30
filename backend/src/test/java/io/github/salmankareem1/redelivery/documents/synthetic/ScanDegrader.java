package io.github.salmankareem1.redelivery.documents.synthetic;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * Turns a clean text PDF into what a photocopied-and-scanned sheet looks like: grey, slightly rotated,
 * blurred, speckled and JPEG-compressed, with no text layer left. Deterministic: the same seed gives the
 * same pixels, so accuracy runs are comparable.
 */
final class ScanDegrader {

    static final int DPI = 110;
    private static final float JPEG_QUALITY = 0.55f;

    private ScanDegrader() {
    }

    /** One degraded greyscale image per page. */
    static List<BufferedImage> degrade(PDDocument clean, long seed) throws IOException {
        Random random = new Random(seed);
        PDFRenderer renderer = new PDFRenderer(clean);
        List<BufferedImage> pages = new ArrayList<>();
        for (int i = 0; i < clean.getNumberOfPages(); i++) {
            BufferedImage page = renderer.renderImageWithDPI(i, DPI, ImageType.GRAY);
            double angle = (random.nextDouble() - 0.5) * 3.0;   // within ±1.5 degrees
            page = blur(rotate(page, angle));
            speckle(page, random);
            pages.add(page);
        }
        return pages;
    }

    /** An image-only PDF: each page is one JPEG, so there is no text for a reader to copy. */
    static byte[] toScannedPdf(List<BufferedImage> pages) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (BufferedImage image : pages) {
                PDRectangle size = new PDRectangle(image.getWidth() * 72f / DPI, image.getHeight() * 72f / DPI);
                PDPage page = new PDPage(size);
                doc.addPage(page);
                PDImageXObject xobject = JPEGFactory.createFromImage(doc, image, JPEG_QUALITY);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.drawImage(xobject, 0, 0, size.getWidth(), size.getHeight());
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    static byte[] toJpeg(BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(JPEG_QUALITY);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            writer.write(null, new IIOImage(image, null, null), param);
            writer.dispose();
            ios.flush();
            return out.toByteArray();
        }
    }

    private static BufferedImage rotate(BufferedImage src, double degrees) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = out.createGraphics();
        g.setColor(new Color(236, 236, 236));   // off-white paper
        g.fillRect(0, 0, out.getWidth(), out.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.rotate(Math.toRadians(degrees), src.getWidth() / 2.0, src.getHeight() / 2.0);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    private static BufferedImage blur(BufferedImage src) {
        float w = 1f / 9f;
        float[] kernel = {w, w, w, w, w, w, w, w, w};
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        new ConvolveOp(new Kernel(3, 3, kernel), ConvolveOp.EDGE_NO_OP, null).filter(src, out);
        return out;
    }

    /** Scattered dark and light specks, like dust and toner noise. */
    private static void speckle(BufferedImage image, Random random) {
        int specks = image.getWidth() * image.getHeight() / 400;
        for (int i = 0; i < specks; i++) {
            int x = random.nextInt(image.getWidth());
            int y = random.nextInt(image.getHeight());
            int v = random.nextBoolean() ? 90 + random.nextInt(60) : 255;
            image.setRGB(x, y, new Color(v, v, v).getRGB());
        }
    }
}
