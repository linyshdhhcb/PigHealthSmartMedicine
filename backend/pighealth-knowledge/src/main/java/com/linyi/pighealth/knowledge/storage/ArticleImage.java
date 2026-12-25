package com.linyi.pighealth.knowledge.storage;

import com.linyi.pighealth.system.exception.ApiError;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.awt.Graphics2D;
import java.io.*;
import java.util.Locale;
import static com.linyi.pighealth.system.exception.ApiError.*;

/** Passive, bounded, freshly encoded raster images only; no original metadata or arbitrary payload. */
public record ArticleImage(byte[] bytes, String mediaType, int width, int height) {
    public static ArticleImage normalize(MultipartFile file) {
        require(file != null && !file.isEmpty() && file.getSize() <= 4 * 1024 * 1024, 422, "INVALID_ARTICLE_IMAGE");
        ImageReader reader = null;
        try (var raw = file.getInputStream(); var stream = new MemoryCacheImageInputStream(raw)) {
            var readers = ImageIO.getImageReaders(stream);
            require(readers.hasNext(), 422, "INVALID_ARTICLE_IMAGE");
            reader = readers.next();
            String format = reader.getFormatName().toUpperCase(Locale.ROOT);
            String mime = format.equals("PNG") ? "image/png" : format.equals("JPEG") ? "image/jpeg" : "";
            require(!mime.isEmpty() && (mime.equalsIgnoreCase(file.getContentType())
                    || "application/octet-stream".equalsIgnoreCase(file.getContentType())), 422, "INVALID_ARTICLE_IMAGE");
            String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
            require(format.equals("PNG") ? name.endsWith(".png") : name.endsWith(".jpg") || name.endsWith(".jpeg"), 422, "INVALID_ARTICLE_IMAGE");
            reader.setInput(stream, true, true);
            int w = reader.getWidth(0), h = reader.getHeight(0);
            require(w > 0 && h > 0 && w <= 4096 && h <= 4096 && (long)w*h <= 8_000_000, 422, "INVALID_ARTICLE_IMAGE");
            BufferedImage decoded = reader.read(0);
            require(decoded != null, 422, "INVALID_ARTICLE_IMAGE");
            var clean = new BufferedImage(w,h,format.equals("PNG") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            Graphics2D g = clean.createGraphics();
            try { g.drawImage(decoded,0,0,null); } finally { g.dispose(); decoded.flush(); }
            var out = new ByteArrayOutputStream();
            try { require(ImageIO.write(clean,format,out),422,"INVALID_ARTICLE_IMAGE"); }
            finally { clean.flush(); }
            require(out.size() > 0 && out.size() <= 8 * 1024 * 1024,422,"INVALID_ARTICLE_IMAGE");
            return new ArticleImage(out.toByteArray(),mime,w,h);
        } catch (ApiError e) { throw e; }
        catch (IOException | RuntimeException e) { throw new ApiError(422,"INVALID_ARTICLE_IMAGE"); }
        finally { if (reader != null) reader.dispose(); }
    }
}
