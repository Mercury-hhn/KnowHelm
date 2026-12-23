package com.example.learning.storage;

import com.example.learning.common.exception.BizException;
import org.apache.commons.io.FilenameUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.io.File;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileStorageServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void storeShouldPersistAndSanitize() throws IOException {
        FileStorageService service = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(5));
        MockMultipartFile file = new MockMultipartFile("file", "..\\测试.png", "image/png", new byte[]{1, 2, 3});
        FileStorageService.StoredFile stored = service.store(file);

        assertThat(stored.url()).startsWith("/files/");
        assertThat(stored.type()).isEqualTo("png");
        Path saved = tempDir
            .resolve(LocalDate.now().toString())
            .resolve(Path.of(stored.relativePath()).getFileName());
        assertThat(Files.exists(saved)).isTrue();
        String expectedName = FilenameUtils.getName("..\\测试.png").replaceAll("[^A-Za-z0-9._-]", "_");
        assertThat(stored.originalName()).isEqualTo(expectedName);
    }

    @Test
    void invalidExtensionThrowsException() {
        FileStorageService service = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofKilobytes(10));
        MockMultipartFile file = new MockMultipartFile("file", "shell.exe", "application/octet-stream", new byte[]{1});
        assertThatThrownBy(() -> service.store(file)).isInstanceOf(BizException.class);
    }

    @Test
    void missingStoredFileReturnsNotFoundIncludingAfterPhysicalDeletion() throws IOException {
        var storage = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(1));
        assertThatThrownBy(() -> storage.readStoredBytesByUrl("/files/missing.pdf"))
            .isInstanceOfSatisfying(BizException.class, error -> {
                assertThat(error.getCode()).isEqualTo(404);
                assertThat(error.getMessage()).isEqualTo("文件不存在");
            });
        Files.write(tempDir.resolve("deleted.pdf"), new byte[]{1, 2});
        assertThat(storage.readStoredBytesByUrl("/files/deleted.pdf")).containsExactly((byte) 1, (byte) 2);
        Files.delete(tempDir.resolve("deleted.pdf"));
        assertThatThrownBy(() -> storage.readStoredBytesByUrl("/files/deleted.pdf"))
            .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(404));
    }

    @Test
    void otherStoredFileReadIoFailureRemainsServerError() throws IOException {
        var storage = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(1));
        // Reading a directory raises IOException without changing permissions or a broad root.
        Files.createDirectory(tempDir.resolve("directory.pdf"));
        assertThatThrownBy(() -> storage.readStoredBytesByUrl("/files/directory.pdf"))
            .isInstanceOfSatisfying(BizException.class, error -> {
                assertThat(error.getCode()).isEqualTo(500);
                assertThat(error.getMessage()).isEqualTo("读取文件失败，请稍后再试");
            });
    }

    @Test
    void storeRemovesPartiallyWrittenFileWhenTransferFails() throws IOException {
        FileStorageService service = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(5));
        org.springframework.web.multipart.MultipartFile file = new org.springframework.web.multipart.MultipartFile() {
            @Override public String getName() { return "file"; }
            @Override public String getOriginalFilename() { return "broken.pdf"; }
            @Override public String getContentType() { return "application/pdf"; }
            @Override public boolean isEmpty() { return false; }
            @Override public long getSize() { return 4; }
            @Override public byte[] getBytes() { return new byte[]{1, 2, 3, 4}; }
            @Override public InputStream getInputStream() { return InputStream.nullInputStream(); }
            @Override public void transferTo(File destination) throws IOException {
                Files.write(destination.toPath(), new byte[]{1, 2});
                throw new IOException("simulated transfer failure");
            }
            @Override public void transferTo(Path destination) throws IOException {
                Files.write(destination, new byte[]{1, 2});
                throw new IOException("simulated transfer failure");
            }
        };

        assertThatThrownBy(() -> service.store(file))
            .isInstanceOf(BizException.class)
            .hasMessage("文件保存失败，请稍后再试");

        Path today = tempDir.resolve(LocalDate.now().toString());
        assertThat(Files.exists(today)).isTrue();
        try (var entries = Files.list(today)) {
            assertThat(entries).noneMatch(Files::isRegularFile);
        }
    }

    @Test
    void saveBytesRemovesPartiallyWrittenFileWhenWriteFails() throws IOException {
        FileStorageService service = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(5)) {
            @Override
            protected void writeBytes(Path target, byte[] data) throws IOException {
                Files.write(target, new byte[]{1, 2});
                throw new IOException("simulated write failure");
            }
        };

        assertThatThrownBy(() -> service.saveBytes(new byte[]{1, 2, 3}, "audio.mp3", "audio/mpeg"))
            .isInstanceOf(BizException.class)
            .hasMessage("文件保存失败，请稍后再试");

        Path today = tempDir.resolve(LocalDate.now().toString());
        assertThat(Files.exists(today)).isTrue();
        try (var entries = Files.list(today)) {
            assertThat(entries).noneMatch(Files::isRegularFile);
        }
    }

    @Test
    void cleanupOnlyResolvesOwnedPrefixAndRejectsTraversalOrExternalUrls() {
        var storage = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(1));
        assertThat(storage.resolveOwnedRelativePathFromUrl("/files/day/answer.pdf?download=1"))
            .contains("day/answer.pdf");
        for (String url : new String[] {"https://external.example/files/answer.pdf", "//external/files/answer.pdf",
            "/other/files/answer.pdf", "/files/../../answer.pdf", "/files/%2e%2e/%2e%2e/answer.pdf",
            "/files//answer.pdf", "/files/", "answer.pdf"}) {
            assertThat(storage.resolveOwnedRelativePathFromUrl(url)).as(url).isEmpty();
        }
        var absolute = new FileStorageService(tempDir.toString(), "https://school.example/files/", DataSize.ofMegabytes(1));
        assertThat(absolute.resolveOwnedRelativePathFromUrl("https://school.example/files/day/answer.pdf"))
            .contains("day/answer.pdf");
        assertThat(absolute.resolveOwnedRelativePathFromUrl("https://other.example/files/day/answer.pdf")).isEmpty();
    }

    @Test
    void storeImageWithVariantsGeneratesThumbnails() throws IOException {
        FileStorageService service = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(5));
        BufferedImage image = new BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB);
        Path imagePath = tempDir.resolve("source.png");
        ImageIO.write(image, "png", imagePath.toFile());
        MockMultipartFile file = new MockMultipartFile("file", "cover.png", "image/png", Files.readAllBytes(imagePath));

        FileStorageService.ImageAsset asset = service.storeImageWithVariants(file);
        assertThat(asset.originalUrl()).startsWith("/files/covers/");
        assertThat(asset.variants()).containsKeys("16x9", "4x3", "1x1");
        for (String url : asset.variants().values()) {
            String relative = url.replaceFirst("^/files/", "");
            Path stored = tempDir.resolve(relative);
            assertThat(Files.exists(stored)).isTrue();
        }
    }

    @Test
    void storeImageWithVariantsRemovesOriginalWhenImageCannotBeDecoded() throws IOException {
        FileStorageService service = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(5));
        MockMultipartFile file = new MockMultipartFile("file", "broken.png", "image/png", new byte[]{1, 2, 3, 4});

        assertThatThrownBy(() -> service.storeImageWithVariants(file))
            .isInstanceOf(BizException.class)
            .hasMessage("无法读取图片内容");

        Path today = tempDir.resolve("covers").resolve(LocalDate.now().toString());
        assertThat(Files.exists(today)).isTrue();
        try (var entries = Files.list(today)) {
            assertThat(entries).noneMatch(Files::isRegularFile);
        }
    }

    @Test
    void avatarStorageIsOwnerScopedAndBoundedReadsRejectOversizedAssets() throws IOException {
        var storage = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(1));
        String url = storage.saveAvatarBytes(42, new byte[] {1, 2, 3});
        assertThat(url).matches("/files/avatars/42/[a-f0-9]{32}\\.png");
        assertThat(storage.readStoredBytesByUrl(url, 3)).containsExactly((byte) 1, (byte) 2, (byte) 3);
        assertThatThrownBy(() -> storage.readStoredBytesByUrl(url, 2))
            .isInstanceOfSatisfying(BizException.class, failure -> assertThat(failure.getCode()).isEqualTo(400));
        storage.deleteByUrl(url);
        assertThatThrownBy(() -> storage.readStoredBytesByUrl(url, 3))
            .isInstanceOfSatisfying(BizException.class, failure -> assertThat(failure.getCode()).isEqualTo(404));
    }

    @Test
    void avatarStorageRemovesPartialFileOnWriteFailure() throws IOException {
        var storage = new FileStorageService(tempDir.toString(), "/files/", DataSize.ofMegabytes(1)) {
            @Override protected void writeBytes(Path target, byte[] bytes) throws IOException {
                Files.write(target, new byte[] {1});
                throw new IOException("synthetic avatar write failure");
            }
        };
        assertThatThrownBy(() -> storage.saveAvatarBytes(42, new byte[] {1, 2, 3}))
            .isInstanceOfSatisfying(BizException.class, failure -> assertThat(failure.getCode()).isEqualTo(500));
        try (var files = Files.walk(tempDir)) {
            assertThat(files.filter(Files::isRegularFile).count()).isZero();
        }
    }
}
