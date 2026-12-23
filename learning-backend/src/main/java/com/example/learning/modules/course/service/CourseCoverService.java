package com.example.learning.modules.course.service;

import com.example.learning.common.exception.BizException;
import com.example.learning.config.RedisCacheConfig;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Saves the course and its image in one transaction; previews stay in the browser. */
@Service
@RequiredArgsConstructor
@Slf4j
public class CourseCoverService {
    private final CourseMapper courseMapper;
    private final CourseService courseService;
    private final FileStorageService storage;
    private final DocumentFileCleanupService cleanup;

    @Transactional
    @CacheEvict(value = RedisCacheConfig.CACHE_COURSES, allEntries = true)
    public Course save(Course course, MultipartFile file, Long operatorId, boolean admin) {
        if (operatorId == null) throw new BizException(401, "未登录或会话已过期");
        if (course.getTitle() == null || course.getTitle().isBlank() || course.getTitle().length() > 255) {
            throw new BizException(400, "课程名称不能为空且不能超过255字");
        }
        String filename = file.getOriginalFilename();
        String extension = filename == null ? "" : filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (file.isEmpty() || !List.of("png", "jpg", "jpeg").contains(extension)) {
            throw new BizException(400, "封面请选择PNG或JPEG图片");
        }
        Course existing = null;
        if (course.getId() != null) {
            existing = courseMapper.selectForUpdate(course.getId());
            if (existing == null) throw new BizException(404, "课程不存在");
            if (!admin && !Objects.equals(existing.getTeacherId(), operatorId)) {
                throw new BizException(403, "无权修改该课程");
            }
        }

        // MyBatis may return the same row object to CourseService in this transaction.
        String oldCover = existing == null ? null : existing.getCover();
        FileStorageService.ImageAsset asset = storage.storeImageWithVariants(file);
        List<String> uploaded = new ArrayList<>(asset.variants().values());
        uploaded.add(asset.originalUrl());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) return;
                for (String url : uploaded) {
                    try {
                        storage.resolveOwnedRelativePathFromUrl(url).ifPresent(cleanup::enqueueRolledBackUpload);
                    } catch (RuntimeException failure) {
                        // Orphan reconciliation retries recovery after database/process failures.
                        log.warn("[COURSE][COVER] unable to enqueue rolled-back image url={}", url, failure);
                    }
                }
            }
        });
        course.setCover(asset.originalUrl());
        if (existing == null) {
            return courseService.createCourse(course, operatorId, admin);
        }
        courseService.updateCourse(course, operatorId, admin);
        if (oldCover != null && !oldCover.equals(asset.originalUrl())) {
            storage.resolveOwnedRelativePathFromUrl(oldCover).ifPresent(path -> {
                cleanup.enqueueAfterCommit(path);
                if (path.matches(".*\\.(?i:png|jpg|jpeg)$")) {
                    int dot = path.lastIndexOf('.');
                    for (String suffix : List.of("16x9", "4x3", "1x1")) {
                        cleanup.enqueueAfterCommit(path.substring(0, dot) + "_" + suffix + path.substring(dot));
                    }
                }
            });
        }
        return courseMapper.selectById(course.getId());
    }
}
