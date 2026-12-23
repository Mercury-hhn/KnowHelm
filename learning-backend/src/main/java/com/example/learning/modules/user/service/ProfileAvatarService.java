package com.example.learning.modules.user.service;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileReferenceLockService;
import com.example.learning.storage.FileStorageService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Authenticated, private account pictures; never binds a client-supplied file URL. */
@Slf4j
@Service
public class ProfileAvatarService {
    private static final int OUTPUT_EDGE = 512;
    private final UserMapper users;
    private final FileStorageService storage;
    private final DocumentFileCleanupService cleanup;
    private final FileReferenceLockService referenceLocks;
    private final long maximumBytes;
    private final int maximumEdge;
    private final long maximumPixels;

    public ProfileAvatarService(UserMapper users, FileStorageService storage,
                                DocumentFileCleanupService cleanup, FileReferenceLockService referenceLocks,
                                @Value("${profile.avatar.max-size:5MB}") DataSize maximumSize,
                                @Value("${profile.avatar.max-edge:8192}") int maximumEdge,
                                @Value("${profile.avatar.max-pixels:16000000}") long maximumPixels) {
        this.users = users;
        this.storage = storage;
        this.cleanup = cleanup;
        this.referenceLocks = referenceLocks;
        this.maximumBytes = maximumSize.toBytes();
        this.maximumEdge = maximumEdge;
        this.maximumPixels = maximumPixels;
        if (maximumBytes <= 0 || maximumBytes >= Integer.MAX_VALUE || maximumEdge <= 0 || maximumPixels <= 0) {
            throw new IllegalArgumentException("Avatar limits must be positive and bounded");
        }
    }

    @Transactional
    public User save(Long userId, MultipartFile file, String expectedAvatar) {
        String expected = normalizeReference(expectedAvatar);
        byte[] normalized = normalizeImage(file);
        User current = lockedUser(userId);
        String oldAvatar = normalizeReference(current.getAvatar());
        referenceLocks.lockReferences(oldAvatar);
        if (isOwnedAvatar(oldAvatar, userId)) {
            try {
                if (Arrays.equals(normalized, storage.readStoredBytesByUrl(oldAvatar, maximumBytes))) {
                    return current;
                }
            } catch (BizException ex) {
                if (ex.getCode() != 404) throw ex;
                // The owner may explicitly repair a missing avatar with the same
                // expected reference. Never treat a missing file as a saved image.
            }
        }
        if (!Objects.equals(expected, oldAvatar)) {
            throw new BizException(409, "头像已发生变化，请先回读当前头像后再保存");
        }

        String uploaded = storage.saveAvatarBytes(userId, normalized);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) return;
                try {
                    storage.resolveOwnedRelativePathFromUrl(uploaded).ifPresent(cleanup::enqueueRolledBackUpload);
                } catch (RuntimeException failure) {
                    // The existing orphan reconciler covers crashes or a database
                    // outage preventing the independent cleanup intent from committing.
                    log.warn("[PROFILE][AVATAR] unable to enqueue rolled-back upload", failure);
                }
            }
        });
        referenceLocks.lockReferences(oldAvatar, uploaded);
        if (users.updateAvatar(userId, uploaded) != 1) {
            throw new BizException(503, "头像保存结果暂不可用，请回读后重试");
        }
        storage.resolveOwnedRelativePathFromUrl(oldAvatar).ifPresent(cleanup::enqueueAfterCommit);
        current.setAvatar(uploaded);
        return current;
    }

    @Transactional
    public byte[] read(Long userId) {
        User current = lockedUser(userId);
        String avatar = normalizeReference(current.getAvatar());
        if (!isOwnedAvatar(avatar, userId)) throw new BizException(404, "暂无可读取的头像");
        referenceLocks.lockReferences(avatar);
        return storage.readStoredBytesByUrl(avatar, maximumBytes);
    }

    private User lockedUser(Long userId) {
        if (userId == null || userId <= 0) throw new BizException(401, "未登录或会话已失效");
        User user = users.selectForUpdate(userId);
        if (user == null) throw new BizException(404, "用户不存在");
        return user;
    }

    private boolean isOwnedAvatar(String url, long userId) {
        return StringUtils.hasText(url) && storage.resolveOwnedRelativePathFromUrl(url)
            .filter(path -> path.matches("avatars/" + userId + "/[a-f0-9]{32}\\.png")).isPresent();
    }

    private String normalizeReference(String reference) {
        if (reference == null || reference.isBlank()) return null;
        String normalized = reference.trim();
        if (normalized.length() > 500) throw new BizException(400, "头像引用过长");
        return normalized;
    }

    private byte[] normalizeImage(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BizException(400, "请选择PNG或JPEG头像");
        if (file.getSize() > maximumBytes) throw new BizException(400, "头像文件大小超过限制");
        String filename = file.getOriginalFilename();
        String extension = filename == null ? "" : FilenameUtils.getExtension(filename).toLowerCase(Locale.ROOT);
        boolean png = "png".equals(extension);
        if (!png && !Set.of("jpg", "jpeg").contains(extension)) {
            throw new BizException(400, "头像仅支持PNG或JPEG图片");
        }
        String expectedMime = png ? "image/png" : "image/jpeg";
        if (!expectedMime.equalsIgnoreCase(file.getContentType())) {
            throw new BizException(400, "头像文件类型与扩展名不匹配");
        }
        try (var source = file.getInputStream()) {
            byte[] bytes = source.readNBytes((int) maximumBytes + 1);
            if (bytes.length > maximumBytes) throw new BizException(400, "头像文件大小超过限制");
            try (var imageInput = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(imageInput);
                if (!readers.hasNext()) throw new BizException(400, "无法读取头像图片");
                ImageReader reader = readers.next();
                try {
                    reader.setInput(imageInput, true, true);
                    String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    if (!format.equals(png ? "png" : "jpeg")) {
                        throw new BizException(400, "头像实际格式与文件类型不匹配");
                    }
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    if (width <= 0 || height <= 0 || width > maximumEdge || height > maximumEdge
                        || (long) width * height > maximumPixels) {
                        throw new BizException(400, "头像图片尺寸超过限制");
                    }
                    BufferedImage decoded = reader.read(0);
                    if (decoded == null) throw new BizException(400, "无法读取头像图片");
                    double scale = Math.min(1d, (double) OUTPUT_EDGE / Math.max(width, height));
                    BufferedImage picture = new BufferedImage(Math.max(1, (int) Math.round(width * scale)),
                        Math.max(1, (int) Math.round(height * scale)), BufferedImage.TYPE_INT_ARGB);
                    Graphics2D graphics = picture.createGraphics();
                    try {
                        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                        graphics.drawImage(decoded, 0, 0, picture.getWidth(), picture.getHeight(), null);
                    } finally {
                        graphics.dispose();
                        decoded.flush();
                    }
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    try {
                        if (!ImageIO.write(picture, "png", output)) {
                            throw new BizException(500, "头像图片处理暂不可用");
                        }
                        byte[] normalized = output.toByteArray();
                        if (normalized.length > maximumBytes) {
                            throw new BizException(400, "头像处理后大小超过限制");
                        }
                        return normalized;
                    } finally {
                        picture.flush();
                    }
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            throw new BizException(400, "无法读取头像图片");
        }
    }
}
