package com.example.learning.storage;

import com.example.learning.common.exception.BizException;
import org.apache.commons.io.FilenameUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 文件存储服务：将上传的文件存储到本地目录，并生成可访问的 URL。
 */
@Service
public class FileStorageService {

    private final Path root;
    private final String publicPrefix;
    private final Set<String> whitelist = Set.of(
        // 视频
        "mp4", "webm", "mov", "avi",
        // 音频
        "mp3", "wav", "ogg",
        // 文档
        "pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx", "txt", "md", "srt", "vtt",
        // 图片
        "png", "jpg", "jpeg", "gif", "webp",
        // 压缩包
        "zip", "rar", "7z"
    );
    private final Map<String, String> mimeWhitelist = Map.ofEntries(
        // 视频
        Map.entry("mp4", "video/mp4"),
        Map.entry("webm", "video/webm"),
        Map.entry("mov", "video/quicktime"),
        Map.entry("avi", "video/x-msvideo"),
        // 音频
        Map.entry("mp3", "audio/mpeg"),
        Map.entry("wav", "audio/wav"),
        Map.entry("ogg", "audio/ogg"),
        // 文档
        Map.entry("pdf", "application/pdf"),
        Map.entry("doc", "application/msword"),
        Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        Map.entry("ppt", "application/vnd.ms-powerpoint"),
        Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
        Map.entry("xls", "application/vnd.ms-excel"),
        Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        Map.entry("txt", "text/plain"),
        Map.entry("md", "text/markdown"),
        Map.entry("srt", "application/x-subrip"),
        Map.entry("vtt", "text/vtt"),
        // 图片
        Map.entry("png", "image/png"),
        Map.entry("jpg", "image/jpeg"),
        Map.entry("jpeg", "image/jpeg"),
        Map.entry("gif", "image/gif"),
        Map.entry("webp", "image/webp"),
        // 压缩包
        Map.entry("zip", "application/zip"),
        Map.entry("rar", "application/x-rar-compressed"),
        Map.entry("7z", "application/x-7z-compressed")
    );
    private final DataSize maxSize;

    public FileStorageService(@Value("${storage.local-path}") String root,
                              @Value("${storage.public-prefix}") String publicPrefix,
                              @Value("${spring.servlet.multipart.max-file-size}") DataSize maxSize) {
        this.root = Paths.get(root).toAbsolutePath().normalize();
        this.publicPrefix = publicPrefix.endsWith("/") ? publicPrefix : publicPrefix + "/";
        this.maxSize = maxSize;
    }

    private static final ThreadLocal<String> ACTIVE_NAMESPACE = new ThreadLocal<>();

    public static <T> T withNamespace(String namespace, java.util.function.Supplier<T> action) {
        String previous = ACTIVE_NAMESPACE.get();
        ACTIVE_NAMESPACE.set(namespace);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                ACTIVE_NAMESPACE.remove();
            } else {
                ACTIVE_NAMESPACE.set(previous);
            }
        }
    }

    /**
     * 存储文件并返回基本信息。
     */
    public StoredFile store(MultipartFile file) {
        return store(file, ACTIVE_NAMESPACE.get());
    }

    /**
     * 按业务命名空间存储文件（如 resources / submissions / documents / covers），实现文件域隔离。
     */
    public StoredFile store(MultipartFile file, String namespace) {
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "文件为空");
        }
        if (file.getSize() > maxSize.toBytes()) {
            throw new BizException(400, "文件大小超过限制");
        }
        String ext = determineExtension(file);
        validateMime(file, ext);
        String safeNamespace = normalizeNamespace(namespace);
        Path target = null;
        try {
            LocalDate today = LocalDate.now();
            Path dir = safeNamespace == null ? root.resolve(today.toString()) : root.resolve(safeNamespace).resolve(today.toString());
            Files.createDirectories(dir);
            String safeFilename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
            target = dir.resolve(safeFilename);
            file.transferTo(target);
            String relativePath = safeNamespace == null
                ? today + "/" + safeFilename
                : safeNamespace + "/" + today + "/" + safeFilename;
            String url = publicPrefix + relativePath;
            return new StoredFile(url, relativePath, file.getSize(), ext, sanitizeOriginalName(file.getOriginalFilename()));
        } catch (IOException e) {
            deletePartiallyWrittenFile(target, e);
            throw new BizException(500, "文件保存失败，请稍后再试");
        } catch (RuntimeException e) {
            deletePartiallyWrittenFile(target, e);
            throw e;
        }
    }

    private String normalizeNamespace(String namespace) {
        if (!StringUtils.hasText(namespace)) {
            return null;
        }
        String normalized = namespace.trim().toLowerCase();
        if (!normalized.matches("^[a-z0-9_-]{1,32}$")) {
            throw new BizException(400, "非法文件命名空间");
        }
        return normalized;
    }

    private void deletePartiallyWrittenFile(Path target, Throwable failure) {
        if (target == null) {
            return;
        }
        try {
            Files.deleteIfExists(target);
        } catch (IOException | RuntimeException cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
    }

    /**
     * 保存字节数组到文件。
     */
    public String saveBytes(byte[] data, String fileName, String contentType) {
        return saveBytes(data, fileName, contentType, ACTIVE_NAMESPACE.get());
    }

    /**
     * 按业务命名空间保存字节数组到文件。
     */
    public String saveBytes(byte[] data, String fileName, String contentType, String namespace) {
        if (data == null || data.length == 0) {
            throw new BizException(400, "文件内容为空");
        }
        if (data.length > maxSize.toBytes()) {
            throw new BizException(400, "文件大小超过限制");
        }
        String ext = FilenameUtils.getExtension(fileName);
        if (!StringUtils.hasText(ext)) {
            throw new BizException(400, "缺少文件扩展名");
        }
        String normalized = ext.toLowerCase();
        if (!whitelist.contains(normalized)) {
            throw new BizException(400, "不支持的文件类型");
        }
        String expectedMime = mimeWhitelist.get(normalized);
        if (expectedMime != null && contentType != null && !contentType.equalsIgnoreCase(expectedMime)) {
            throw new BizException(400, "文件类型与扩展名不匹配");
        }
        String safeNamespace = normalizeNamespace(namespace);
        Path target = null;
        try {
            LocalDate today = LocalDate.now();
            Path dir = safeNamespace == null ? root.resolve(today.toString()) : root.resolve(safeNamespace).resolve(today.toString());
            Files.createDirectories(dir);
            String safeFilename = UUID.randomUUID().toString().replace("-", "") + "." + normalized;
            target = dir.resolve(safeFilename);
            writeBytes(target, data);
            String relativePath = safeNamespace == null
                ? today + "/" + safeFilename
                : safeNamespace + "/" + today + "/" + safeFilename;
            return publicPrefix + relativePath;
        } catch (IOException e) {
            deletePartiallyWrittenFile(target, e);
            throw new BizException(500, "文件保存失败，请稍后再试");
        } catch (RuntimeException e) {
            deletePartiallyWrittenFile(target, e);
            throw e;
        }
    }

    protected void writeBytes(Path target, byte[] data) throws IOException {
        Files.write(target, data);
    }

    /** Avatar URLs are a separate owner-scoped namespace, never arbitrary uploads. */
    public String saveAvatarBytes(long userId, byte[] png) {
        if (userId <= 0 || png == null || png.length == 0 || png.length > maxSize.toBytes()) {
            throw new BizException(400, "头像文件大小超过限制");
        }
        Path target = null;
        try {
            Path directory = root.resolve("avatars").resolve(Long.toString(userId));
            Files.createDirectories(directory);
            String filename = UUID.randomUUID().toString().replace("-", "") + ".png";
            target = directory.resolve(filename);
            writeBytes(target, png);
            return publicPrefix + "avatars/" + userId + "/" + filename;
        } catch (IOException ex) {
            deletePartiallyWrittenFile(target, ex);
            throw new BizException(500, "头像文件保存失败，请稍后再试");
        } catch (RuntimeException ex) {
            deletePartiallyWrittenFile(target, ex);
            throw ex;
        }
    }

    public ImageAsset storeImageWithVariants(MultipartFile file) {
        StoredFile stored = store(file, "covers");
        if (!isImageType(stored.type())) {
            return new ImageAsset(stored.url(), Map.of());
        }
        Map<String, String> variants = new HashMap<>();
        try {
            Path sourcePath = resolveRelativePath(stored.relativePath());
            BufferedImage source = ImageIO.read(sourcePath.toFile());
            if (source == null) {
                throw new BizException(400, "无法读取图片内容");
            }
            boolean preserveAlpha = "png".equalsIgnoreCase(stored.type());

            BufferedImage crop16x9 = cropToAspect(source, 16, 9);
            variants.put("16x9", writeVariant(resize(crop16x9, 1280, 720, preserveAlpha), sourcePath, stored.type(), "16x9"));

            BufferedImage crop4x3 = cropToAspect(source, 4, 3);
            variants.put("4x3", writeVariant(resize(crop4x3, 1024, 768, preserveAlpha), sourcePath, stored.type(), "4x3"));

            BufferedImage crop1x1 = cropToAspect(source, 1, 1);
            variants.put("1x1", writeVariant(resize(crop1x1, 720, 720, preserveAlpha), sourcePath, stored.type(), "1x1"));

            return new ImageAsset(stored.url(), variants);
        } catch (BizException ex) {
            cleanupImageArtifacts(stored, variants, ex);
            throw ex;
        } catch (IOException ex) {
            BizException failure = new BizException(500, "封面处理失败，请稍后再试");
            cleanupImageArtifacts(stored, variants, failure);
            throw failure;
        } catch (RuntimeException ex) {
            cleanupImageArtifacts(stored, variants, ex);
            throw ex;
        }
    }

    private void cleanupImageArtifacts(StoredFile stored, Map<String, String> variants, Throwable failure) {
        try {
            deleteByUrl(stored.url());
        } catch (RuntimeException cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
        for (String variantUrl : variants.values()) {
            try {
                deleteByUrl(variantUrl);
            } catch (RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
        }
    }

    /**
     * 读取已存储文件的字节内容（用于文档重建索引等场景）。
     */
    public byte[] readStoredBytes(String relativePath) {
        Path path = resolveRelativePath(relativePath);
        try {
            long size = Files.size(path);
            if (size > maxSize.toBytes()) {
                throw new BizException(400, "文件大小超过限制");
            }
            return Files.readAllBytes(path);
        } catch (BizException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BizException(500, "读取文件失败，请稍后再试");
        }
    }

    /**
     * 删除已存储文件（若不存在则忽略）。
     */
    public void deleteStoredFile(String relativePath) {
        Path path = resolveRelativePath(relativePath);
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            throw new BizException(500, "删除文件失败，请稍后再试");
        }
    }

    /**
     * 根据公开访问 URL 删除已存储文件。
     */
    public void deleteByUrl(String fileUrl) {
        if (!StringUtils.hasText(fileUrl)) {
            return;
        }
        Path path = resolvePathFromUrl(fileUrl);
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            throw new BizException(500, "删除文件失败，请稍后再试");
        }
    }

    public byte[] readStoredBytesByUrl(String fileUrl) {
        Path path = resolvePathFromUrl(fileUrl);
        try {
            long size = Files.size(path);
            if (size > maxSize.toBytes()) {
                throw new BizException(400, "文件大小超过限制");
            }
            return Files.readAllBytes(path);
        } catch (BizException ex) {
            throw ex;
        } catch (NoSuchFileException ex) {
            throw new BizException(404, "文件不存在");
        } catch (IOException ex) {
            throw new BizException(500, "读取文件失败，请稍后再试");
        }
    }

    /** Read a small authenticated asset without allocating the global upload limit. */
    public byte[] readStoredBytesByUrl(String fileUrl, long maximumBytes) {
        long limit = Math.min(maximumBytes, maxSize.toBytes());
        if (limit <= 0 || limit >= Integer.MAX_VALUE) {
            throw new IllegalArgumentException("A bounded asset size is required");
        }
        Path path = resolvePathFromUrl(fileUrl);
        try {
            if (Files.size(path) > limit) {
                throw new BizException(400, "文件大小超过限制");
            }
            try (var input = Files.newInputStream(path)) {
                byte[] bytes = input.readNBytes((int) limit + 1);
                if (bytes.length > limit) {
                    throw new BizException(400, "文件大小超过限制");
                }
                return bytes;
            }
        } catch (NoSuchFileException ex) {
            throw new BizException(404, "文件不存在");
        } catch (IOException ex) {
            throw new BizException(500, "读取文件失败，请稍后再试");
        }
    }

    public String resolveRelativePathFromUrl(String fileUrl) {
        Path path = resolvePathFromUrl(fileUrl);
        return root.relativize(path).toString().replace('\\', '/');
    }

    /** Only URLs emitted under this storage prefix may authorize destructive cleanup. */
    public Optional<String> resolveOwnedRelativePathFromUrl(String fileUrl) {
        if (!StringUtils.hasText(fileUrl)) return Optional.empty();
        String candidate = fileUrl.trim();
        if (!candidate.startsWith(publicPrefix)) return Optional.empty();
        try {
            URI suffix = URI.create(candidate.substring(publicPrefix.length()));
            String path = suffix.getPath();
            if (suffix.isAbsolute() || suffix.getRawAuthority() != null
                || !StringUtils.hasText(path) || path.startsWith("/")) return Optional.empty();
            Path resolved = resolveRelativePath(path);
            return Optional.of(root.relativize(resolved).toString().replace('\\', '/'));
        } catch (IllegalArgumentException | BizException invalid) {
            return Optional.empty();
        }
    }

    public String resolveExtensionFromUrl(String fileUrl) {
        if (!StringUtils.hasText(fileUrl)) {
            return "";
        }
        Path path = resolvePathFromUrl(fileUrl);
        String ext = FilenameUtils.getExtension(path.getFileName().toString());
        return ext == null ? "" : ext.toLowerCase();
    }

    /** Lists local upload files old enough for the orphan reconciler to inspect. */
    List<String> listStoredFilesOlderThan(Instant cutoff, int limit) throws IOException {
        if (limit <= 0 || !Files.exists(root)) {
            return List.of();
        }
        try (var paths = Files.walk(root)) {
            List<String> result = new ArrayList<>();
            var iterator = paths.filter(Files::isRegularFile)
                .filter(path -> isOlderThan(path, cutoff))
                .sorted()
                .iterator();
            while (iterator.hasNext() && result.size() < limit) {
                Path path = iterator.next();
                result.add(root.relativize(path).toString().replace('\\', '/'));
            }
            return result;
        }
    }

    private boolean isOlderThan(Path path, Instant cutoff) {
        try {
            return Files.getLastModifiedTime(path).toInstant().isBefore(cutoff);
        } catch (IOException ignored) {
            return false;
        }
    }

    public String determineExtension(MultipartFile file) {
        String ext = FilenameUtils.getExtension(file.getOriginalFilename());
        if (!StringUtils.hasText(ext)) {
            throw new BizException(400, "缺少文件扩展名");
        }
        String normalized = ext.toLowerCase();
        if (!whitelist.contains(normalized)) {
            throw new BizException(400, "不支持的文件类型");
        }
        return normalized;
    }

    private void validateMime(MultipartFile file, String ext) {
        String expected = mimeWhitelist.get(ext);
        if (expected == null) {
            return;
        }
        String actual = file.getContentType();
        if (actual != null && !actual.equalsIgnoreCase(expected)) {
            throw new BizException(400, "文件类型与扩展名不匹配");
        }
    }

    private String sanitizeOriginalName(String original) {
        if (!StringUtils.hasText(original)) {
            return "unknown";
        }
        String name = FilenameUtils.getName(original);
        return name.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private boolean isImageType(String ext) {
        return "png".equalsIgnoreCase(ext) || "jpg".equalsIgnoreCase(ext) || "jpeg".equalsIgnoreCase(ext);
    }

    private Path resolveRelativePath(String relativePath) {
        if (!StringUtils.hasText(relativePath)) {
            throw new BizException(400, "文件路径为空");
        }
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root)) {
            throw new BizException(400, "非法文件路径");
        }
        return resolved;
    }

    private Path resolvePathFromUrl(String fileUrl) {
        String candidate = fileUrl.trim();
        String pathPart = candidate;
        try {
            URI uri = URI.create(candidate);
            if (StringUtils.hasText(uri.getPath())) {
                pathPart = uri.getPath();
            }
        } catch (IllegalArgumentException ignored) {
            // keep raw string
        }

        String prefix = publicPrefix.startsWith("/") ? publicPrefix : "/" + publicPrefix;
        int prefixIndex = pathPart.indexOf(prefix);
        if (prefixIndex >= 0) {
            pathPart = pathPart.substring(prefixIndex + prefix.length());
        } else if (pathPart.startsWith(publicPrefix)) {
            pathPart = pathPart.substring(publicPrefix.length());
        } else if (pathPart.startsWith("/")) {
            pathPart = pathPart.substring(1);
        }
        return resolveRelativePath(pathPart);
    }

    private BufferedImage cropToAspect(BufferedImage source, double aspectWidth, double aspectHeight) {
        double targetRatio = aspectWidth / aspectHeight;
        int srcWidth = source.getWidth();
        int srcHeight = source.getHeight();
        double srcRatio = (double) srcWidth / srcHeight;
        int cropWidth = srcWidth;
        int cropHeight = srcHeight;
        if (srcRatio > targetRatio) {
            cropWidth = (int) Math.round(srcHeight * targetRatio);
        } else if (srcRatio < targetRatio) {
            cropHeight = (int) Math.round(srcWidth / targetRatio);
        }
        int x = Math.max(0, (srcWidth - cropWidth) / 2);
        int y = Math.max(0, (srcHeight - cropHeight) / 2);
        return source.getSubimage(x, y, Math.max(1, cropWidth), Math.max(1, cropHeight));
    }

    private BufferedImage resize(BufferedImage source, int targetWidth, int targetHeight, boolean preserveAlpha) {
        int width = Math.min(targetWidth, source.getWidth());
        int height = Math.min(targetHeight, source.getHeight());
        int imageType = preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage resized = new BufferedImage(width, height, imageType);
        Graphics2D g2d = resized.createGraphics();
        try {
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.drawImage(source, 0, 0, width, height, null);
        } finally {
            g2d.dispose();
        }
        return resized;
    }

    private String writeVariant(BufferedImage image, Path sourcePath, String ext, String suffix) throws IOException {
        Path dir = sourcePath.getParent();
        Files.createDirectories(dir);
        String baseName = FilenameUtils.getBaseName(sourcePath.getFileName().toString());
        String filename = baseName + "_" + suffix + "." + ext;
        Path variantPath = dir.resolve(filename);
        try {
            if (!ImageIO.write(image, ext, variantPath.toFile())) {
                throw new IOException("没有可用的图片写入器: " + ext);
            }
        } catch (IOException | RuntimeException failure) {
            deletePartiallyWrittenFile(variantPath, failure);
            throw failure;
        }
        String relative = root.relativize(variantPath).toString().replace('\\', '/');
        return publicPrefix + relative;
    }

    /**
     * 存储结果
     */
    public record StoredFile(String url, String relativePath, long size, String type, String originalName) {
    }

    /**
     * 图像资源返回值
     */
    public record ImageAsset(String originalUrl, Map<String, String> variants) {
    }
}
