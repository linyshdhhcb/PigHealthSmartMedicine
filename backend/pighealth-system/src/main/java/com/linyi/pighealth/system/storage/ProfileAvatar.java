package com.linyi.pighealth.system.storage;

import com.linyi.pighealth.system.exception.ApiError;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Locale;

import static com.linyi.pighealth.system.exception.ApiError.*;

/** Decode only bounded JPEG/PNG files and persist a freshly encoded 192px PNG. */
public final class ProfileAvatar {
    private ProfileAvatar() {}
    public static byte[] normalize(MultipartFile file) {
        require(file != null && !file.isEmpty() && file.getSize() <= 2 * 1024 * 1024, 422, "INVALID_AVATAR");
        ImageReader reader = null;
        try (var stream = new MemoryCacheImageInputStream(file.getInputStream())) {
            var readers = ImageIO.getImageReaders(stream);
            require(readers.hasNext(), 422, "INVALID_AVATAR");
            reader = readers.next();
            String format = reader.getFormatName().toUpperCase(Locale.ROOT);
            require(format.equals("PNG") || format.equals("JPEG"), 422, "INVALID_AVATAR");
            reader.setInput(stream, true, true);
            int width = reader.getWidth(0), height = reader.getHeight(0);
            require(width > 0 && height > 0 && width <= 4096 && height <= 4096
                    && (long) width * height <= 8_000_000, 422, "INVALID_AVATAR");
            BufferedImage original = reader.read(0);
            require(original != null, 422, "INVALID_AVATAR");
            BufferedImage avatar = new BufferedImage(192, 192, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = avatar.createGraphics();
            try {
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, 192, 192);
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                int side = Math.min(width, height), x = (width - side) / 2, y = (height - side) / 2;
                graphics.drawImage(original, 0, 0, 192, 192, x, y, x + side, y + side, null);
            } finally { graphics.dispose(); original.flush(); }
            var out = new ByteArrayOutputStream();
            require(ImageIO.write(avatar, "PNG", out), 422, "INVALID_AVATAR");
            avatar.flush();
            byte[] data = out.toByteArray();
            require(data.length <= 262144, 422, "INVALID_AVATAR");
            return data;
        } catch (ApiError e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new ApiError(422, "INVALID_AVATAR");
        } finally { if (reader != null) reader.dispose(); }
    }
}
