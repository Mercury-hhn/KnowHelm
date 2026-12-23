package com.example.learning.modules.user;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.user.service.ProfileAvatarService;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileReferenceLockService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Decode admission checks must reject before any user or filesystem mutation. */
class ProfileAvatarImageValidationTest {
    private final UserMapper users = mock(UserMapper.class);
    private final FileStorageService storage = mock(FileStorageService.class);
    private final DocumentFileCleanupService cleanup = mock(DocumentFileCleanupService.class);
    private final FileReferenceLockService locks = mock(FileReferenceLockService.class);
    private final ProfileAvatarService service = new ProfileAvatarService(users, storage, cleanup, locks,
        DataSize.ofMegabytes(5), 8192, 16_000_000);

    @Test
    void missingEmptyUnsupportedAndMimeMismatchedFilesNeverReachPersistence() throws Exception {
        rejected(null, "请选择");
        rejected(new MockMultipartFile("file", "empty.png", "image/png", new byte[0]), "请选择");
        rejected(new MockMultipartFile("file", null, "image/png", png()), "仅支持");
        rejected(new MockMultipartFile("file", "avatar.svg", "image/svg+xml", png()), "仅支持");
        rejected(new MockMultipartFile("file", "avatar.png", "image/jpeg", png()), "扩展名不匹配");
        rejected(new MockMultipartFile("file", "avatar.png", null, png()), "扩展名不匹配");
        verifyNoInteractions(users, storage, cleanup, locks);
    }

    @Test
    void declaredFormatAndActualDecodeFormatMustMatch() throws Exception {
        rejected(new MockMultipartFile("file", "fake.png", "image/png", new byte[] {1, 2, 3}), "无法读取");
        rejected(new MockMultipartFile("file", "fake.jpg", "image/jpeg", png()), "实际格式");
        verifyNoInteractions(users, storage, cleanup, locks);
    }

    @Test
    void bothAdvertisedAndStreamedFileSizeAreBounded() {
        byte[] oversized = new byte[5 * 1024 * 1024 + 1];
        rejected(new MockMultipartFile("file", "large.png", "image/png", oversized), "大小超过");
        rejected(new MockMultipartFile("file", "lying.png", "image/png", oversized) {
            @Override public long getSize() { return 1; }
        }, "大小超过");
        verifyNoInteractions(users, storage, cleanup, locks);
    }

    @Test
    void imageHeaderLimitsAreCheckedBeforePixelDecode() throws Exception {
        // Deliberately no pixel data: a decoder-first implementation would fail
        // with an unreadable-image error instead of the required dimensions guard.
        rejected(new MockMultipartFile("file", "wide.png", "image/png", pngHeader(8193, 1)), "尺寸超过");
        rejected(new MockMultipartFile("file", "pixels.png", "image/png", pngHeader(4097, 4096)), "尺寸超过");
        verifyNoInteractions(users, storage, cleanup, locks);
    }

    @Test
    void unreadableUploadStreamDoesNotReportSuccessOrReachDatabase() throws Exception {
        rejected(new MockMultipartFile("file", "broken.png", "image/png", png()) {
            @Override public java.io.InputStream getInputStream() throws IOException {
                throw new IOException("synthetic upload read failure");
            }
        }, "无法读取");
        verifyNoInteractions(users, storage, cleanup, locks);
    }

    @Test
    void normalizedPngMustAlsoFitAConfiguredSmallerLimit() throws Exception {
        BufferedImage pixels = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
        java.util.Random random = new java.util.Random(42);
        for (int y = 0; y < pixels.getHeight(); y++) {
            for (int x = 0; x < pixels.getWidth(); x++) pixels.setRGB(x, y, random.nextInt());
        }
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        ImageIO.write(pixels, "jpeg", encoded);
        byte[] jpeg = encoded.toByteArray();
        ProfileAvatarService limited = new ProfileAvatarService(users, storage, cleanup, locks,
            DataSize.ofBytes(jpeg.length + 1), 8192, 16_000_000);
        assertThatThrownBy(() -> limited.save(42L, new MockMultipartFile("file", "noise.jpg", "image/jpeg", jpeg), ""))
            .isInstanceOfSatisfying(BizException.class, failure -> assertThat(failure.getCode()).isEqualTo(400))
            .hasMessage("头像处理后大小超过限制");
        verifyNoInteractions(users, storage, cleanup, locks);
    }

    private void rejected(org.springframework.web.multipart.MultipartFile file, String message) {
        assertThatThrownBy(() -> service.save(42L, file, ""))
            .isInstanceOfSatisfying(BizException.class, failure -> assertThat(failure.getCode()).isEqualTo(400))
            .hasMessageContaining(message);
    }

    private byte[] png() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private byte[] pngHeader(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(out);
        data.write(new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10});
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        DataOutputStream dimensions = new DataOutputStream(header);
        dimensions.writeInt(width);
        dimensions.writeInt(height);
        dimensions.write(new byte[] {8, 2, 0, 0, 0});
        chunk(data, "IHDR", header.toByteArray());
        chunk(data, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private void chunk(DataOutputStream out, String type, byte[] bytes) throws IOException {
        byte[] name = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(bytes);
        out.writeInt(bytes.length);
        out.write(name);
        out.write(bytes);
        out.writeInt((int) crc.getValue());
    }
}
