package com.smartbuy.service;

import com.smartbuy.exception.InvalidOperationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;

@Service
public class ProductImageStorageService {

    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );

    private final Path storageDir;

    public ProductImageStorageService(
            @Value("${app.product.image-storage-dir:/app/uploads/products}") String storageDirPath) {
        this.storageDir = Paths.get(storageDirPath).toAbsolutePath().normalize();
    }

    public StoredImageResult storeProductImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidOperationException("Image file must not be empty");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new InvalidOperationException("Image size must not exceed 5 MB");
        }

        String rawContentType = file.getContentType();
        String contentType = rawContentType == null ? "" : rawContentType.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new InvalidOperationException("Unsupported image content type: " + rawContentType + ". Allowed: JPEG, PNG, WEBP");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new InvalidOperationException("Failed to read uploaded image bytes");
        }

        String detectedExtension = detectImageExtension(bytes);
        if (detectedExtension == null) {
            throw new InvalidOperationException("Uploaded file content is not a valid JPEG, PNG, or WEBP image");
        }

        String normalizedContentType = switch (detectedExtension) {
            case "jpg" -> "image/jpeg";
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> contentType;
        };

        String filename = sha256Hex(bytes) + "." + detectedExtension;
        try {
            Files.createDirectories(storageDir);
            Path destination = storageDir.resolve(filename).normalize();
            if (!destination.startsWith(storageDir)) {
                throw new InvalidOperationException("Invalid storage path");
            }
            if (!Files.exists(destination)) {
                Files.write(destination, bytes);
            }
        } catch (IOException ex) {
            throw new InvalidOperationException("Failed to store uploaded product image");
        }

        return new StoredImageResult(
                "/uploads/products/" + filename,
                filename,
                normalizedContentType,
                bytes.length
        );
    }

    private String detectImageExtension(byte[] bytes) {
        if (bytes.length < 12) {
            return null;
        }
        // JPEG: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return "png";
        }
        // WEBP: "RIFF....WEBP"
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public record StoredImageResult(String url, String filename, String contentType, long sizeBytes) {
    }
}
