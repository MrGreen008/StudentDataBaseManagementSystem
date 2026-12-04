package edu.vishvaya.portal.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

public final class ProfilePhoto {
    private ProfilePhoto() {}

    public static byte[] jpeg(byte[] data) {
        if (data.length == 0 || data.length > 2 * 1024 * 1024) throw badRequest("Choose a JPEG or PNG up to 2 MB.");
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(data));
             var output = new ByteArrayOutputStream()) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw badRequest("Choose a readable JPEG or PNG photo.");
            var reader = readers.next();
            try {
                if (!List.of("JPEG", "PNG").contains(reader.getFormatName().toUpperCase(java.util.Locale.ROOT))) {
                    throw badRequest("Choose a JPEG or PNG photo.");
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 4096 || height > 4096) {
                    throw badRequest("Choose a photo with sides of at most 4096 pixels.");
                }
                double scale = Math.min(1.0, 640.0 / Math.max(width, height));
                var resized = new BufferedImage(Math.max(1, (int) (width * scale)),
                        Math.max(1, (int) (height * scale)), BufferedImage.TYPE_INT_RGB);
                var graphics = resized.createGraphics();
                try {
                    graphics.setColor(Color.WHITE);
                    graphics.fillRect(0, 0, resized.getWidth(), resized.getHeight());
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    graphics.drawImage(reader.read(0), 0, 0, resized.getWidth(), resized.getHeight(), null);
                } finally {
                    graphics.dispose();
                }
                ImageIO.write(resized, "jpeg", output);
                return output.toByteArray();
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException exception) {
            throw badRequest("Choose a readable JPEG or PNG photo.");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);
    }
}
