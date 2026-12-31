package com.homeread.module.storage.service;

import com.homeread.config.HomeReadProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 轻量化封面处理器：
 * - 将任意上传/提取的封面缩放并压缩为目标 <30KB 的 JPEG 缩略图，适应 1~5Mbps 小带宽；
 * - 无内置封面（如 TXT 或无图 MOBI）时自动绘制简洁纸质风格默认封面。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CoverImageHelper {

    private static final long TARGET_MAX_COVER_BYTES = 30 * 1024;
    private final HomeReadProperties properties;

    public void compressToCover(InputStream sourceStream, Path targetJpg) throws IOException {
        BufferedImage image = ImageIO.read(sourceStream);
        if (image == null) {
            throw new IOException("无法识别的图片格式");
        }
        compressBufferedImageToCover(image, targetJpg);
    }

    public void compressToCover(byte[] imageBytes, Path targetJpg) throws IOException {
        try (InputStream in = new ByteArrayInputStream(imageBytes)) {
            compressToCover(in, targetJpg);
        }
    }

    public void compressBufferedImageToCover(BufferedImage source, Path targetJpg) throws IOException {
        Files.createDirectories(targetJpg.getParent());
        BufferedImage rgb = toRgbImage(source);

        int maxWidth = properties.getStorage().getMaxCoverWidth();
        int targetWidth = Math.min(rgb.getWidth(), maxWidth);
        double[] qualities = {0.82, 0.72, 0.60, 0.48};

        byte[] result = null;
        for (double quality : qualities) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thumbnails.of(rgb)
                    .width(targetWidth)
                    .keepAspectRatio(true)
                    .outputFormat("jpg")
                    .outputQuality(quality)
                    .toOutputStream(out);
            result = out.toByteArray();
            if (result.length <= TARGET_MAX_COVER_BYTES) {
                break;
            }
            targetWidth = Math.max(240, (int) (targetWidth * 0.85));
        }
        Files.write(targetJpg, result);
    }

    /**
     * 压缩 EPUB 内嵌超大图片（限制最大宽 1600px），显著缩小移动端下载体积。
     */
    public byte[] compressEpubEmbeddedImage(byte[] originalBytes, String extension) {
        try (InputStream in = new ByteArrayInputStream(originalBytes)) {
            BufferedImage img = ImageIO.read(in);
            if (img == null) {
                return originalBytes;
            }
            int maxWidth = properties.getStorage().getMaxEpubImageWidth();
            if (img.getWidth() <= maxWidth && originalBytes.length < 300 * 1024) {
                return originalBytes;
            }
            String outFormat = "png".equalsIgnoreCase(extension) ? "png" : "jpg";
            BufferedImage prepared = "jpg".equals(outFormat) ? toRgbImage(img) : img;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thumbnails.of(prepared)
                    .width(Math.min(prepared.getWidth(), maxWidth))
                    .keepAspectRatio(true)
                    .outputFormat(outFormat)
                    .outputQuality(0.82)
                    .toOutputStream(out);
            byte[] compressed = out.toByteArray();
            return compressed.length < originalBytes.length ? compressed : originalBytes;
        } catch (Exception ex) {
            log.debug("Skipped EPUB embedded image compression: {}", ex.getMessage());
            return originalBytes;
        }
    }

    public void generateFallbackCover(String title, String author, String formatBadge, Path targetJpg) throws IOException {
        int width = 360;
        int height = 500;
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            // 根据书名哈希选择柔和书香配色
            int paletteIdx = Math.abs((title == null ? "" : title).hashCode()) % 5;
            Color[] bgTops = {
                    new Color(38, 70, 83),
                    new Color(45, 58, 75),
                    new Color(88, 62, 54),
                    new Color(42, 77, 65),
                    new Color(74, 58, 92)
            };
            Color[] bgBottoms = {
                    new Color(24, 48, 58),
                    new Color(28, 37, 50),
                    new Color(58, 39, 34),
                    new Color(27, 52, 44),
                    new Color(48, 37, 61)
            };

            GradientPaint paint = new GradientPaint(0, 0, bgTops[paletteIdx], 0, height, bgBottoms[paletteIdx]);
            g.setPaint(paint);
            g.fillRect(0, 0, width, height);

            // 精致书脊与装饰边框
            g.setColor(new Color(255, 255, 255, 28));
            g.fillRect(0, 0, 18, height);
            g.setColor(new Color(255, 255, 255, 50));
            g.drawRect(28, 28, width - 56, height - 56);

            // 格式角标
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            g.setColor(new Color(255, 255, 255, 190));
            g.drawString(formatBadge != null ? formatBadge : "EPUB", 44, 62);

            // 书名多行居中绘制
            String safeTitle = (title == null || title.isBlank()) ? "未命名电子书" : title.trim();
            g.setFont(new Font(Font.SERIF, Font.BOLD, 28));
            g.setColor(new Color(250, 248, 244));
            List<String> lines = wrapText(safeTitle, g.getFontMetrics(), width - 96, 4);
            int startY = 175;
            for (String line : lines) {
                g.drawString(line, 48, startY);
                startY += 40;
            }

            // 作者
            if (author != null && !author.isBlank()) {
                g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
                g.setColor(new Color(220, 224, 230));
                String safeAuthor = author.length() > 18 ? author.substring(0, 18) + "..." : author;
                g.drawString(safeAuthor, 48, height - 54);
            }
        } finally {
            g.dispose();
        }
        compressBufferedImageToCover(canvas, targetJpg);
    }

    private BufferedImage toRgbImage(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_INT_RGB) {
            return src;
        }
        BufferedImage rgb = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, src.getWidth(), src.getHeight());
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return rgb;
    }

    private List<String> wrapText(String text, FontMetrics fm, int maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (fm.stringWidth(current.toString() + ch) > maxWidth) {
                lines.add(current.toString());
                current = new StringBuilder();
                if (lines.size() == maxLines - 1) {
                    String rest = text.substring(i);
                    while (rest.length() > 1 && fm.stringWidth(rest + "...") > maxWidth) {
                        rest = rest.substring(0, rest.length() - 1);
                    }
                    lines.add(rest.length() < text.length() - i ? rest + "..." : rest);
                    return lines;
                }
            }
            current.append(ch);
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }
}
