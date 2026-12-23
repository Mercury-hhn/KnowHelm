package com.example.learning.modules.teachingwrite;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.course.service.CourseCoverService;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileStorageService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/** Idempotent teaching creates, using the existing business services and permissions. */
@Service
public class TeachingWriteService {
    private static final Logger log = LoggerFactory.getLogger(TeachingWriteService.class);
    private final TeachingWriteReceiptRepository receipts;
    private final TransactionTemplate transaction;
    private final ObjectMapper json;
    private final CourseService courses;
    private final CourseCoverService covers;
    private final ClassroomService classrooms;
    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;
    private final ResourceMapper resourceMapper;
    private final FileStorageService storage;
    private final DocumentFileCleanupService cleanup;

    public TeachingWriteService(TeachingWriteReceiptRepository receipts, PlatformTransactionManager manager,
                                ObjectMapper json, CourseService courses, CourseCoverService covers,
                                ClassroomService classrooms, CourseMapper courseMapper,
                                SectionMapper sectionMapper, ResourceMapper resourceMapper,
                                FileStorageService storage, DocumentFileCleanupService cleanup) {
        this.receipts = receipts;
        this.transaction = new TransactionTemplate(manager);
        this.json = json;
        this.courses = courses;
        this.covers = covers;
        this.classrooms = classrooms;
        this.courseMapper = courseMapper;
        this.sectionMapper = sectionMapper;
        this.resourceMapper = resourceMapper;
        this.storage = storage;
        this.cleanup = cleanup;
    }

    public Course createCourse(String key, Course course, long actor, boolean admin) {
        String hash = hash("COURSE_CREATE", courseInput(course, actor, admin, false));
        return execute(actor, admin, key, "COURSE_CREATE", "COURSE", () -> { }, () -> hash,
            () -> courses.createCourse(course, actor, admin), Course::getId).value();
    }

    public Course createCourseWithCover(String key, Course course, MultipartFile file, long actor, boolean admin) {
        Object input = courseInput(course, actor, admin, true);
        return execute(actor, admin, key, "COURSE_CREATE_WITH_COVER", "COURSE", () -> { },
            () -> hash("COURSE_CREATE_WITH_COVER", input, fileInput(file)),
            () -> covers.save(course, file, actor, admin), Course::getId).value();
    }

    public Classroom createClass(String key, long actor, boolean admin, Long teacherId,
                                  String name, String description) {
        String hash = hash("CLASS_CREATE", name, description, teacherId,
            admin && teacherId != null ? teacherId : actor);
        return execute(actor, admin, key, "CLASS_CREATE", "CLASSROOM", () -> { }, () -> hash,
            () -> classrooms.createClassroom(actor, admin, teacherId, name, description), Classroom::getId).value();
    }

    public Section createSection(String key, Section section, long actor, boolean admin) {
        String hash = hash("SECTION_CREATE", section.getCourseId(), section.getTitle(), section.getSort(),
            section.getCreatedAt());
        return execute(actor, admin, key, "SECTION_CREATE", "SECTION",
            () -> courses.assertCourseOwnedBy(section.getCourseId(), actor, admin), () -> hash,
            () -> courses.createSection(section, actor, admin), Section::getId).value();
    }

    public Course cloneCourse(String key, long sourceId, long actor, boolean admin, Long targetTeacherId) {
        String hash = hash("COURSE_CLONE", sourceId, targetTeacherId,
            admin && targetTeacherId != null ? targetTeacherId : actor);
        return execute(actor, admin, key, "COURSE_CLONE", "COURSE",
            () -> courses.assertCourseOwnedBy(sourceId, actor, admin), () -> hash,
            () -> courses.cloneCourse(sourceId, actor, admin, targetTeacherId), Course::getId).value();
    }

    /** Returns after the resource and receipt commit; the controller indexes a first result afterwards. */
    public Execution<Resource> upload(String key, MultipartFile file, long courseId, Long sectionId,
                                       String type, long actor, boolean admin) {
        return execute(actor, admin, key, "RESOURCE_UPLOAD", "RESOURCE",
            () -> courses.assertResourceUploadTarget(courseId, sectionId, actor, admin),
            () -> hash("RESOURCE_UPLOAD", courseId, sectionId, type, fileInput(file)), () -> {
                // The request lock has established that this is a new write, not a replay.
                courses.assertResourceUploadTarget(courseId, sectionId, actor, admin);
                FileStorageService.StoredFile stored = FileStorageService.withNamespace("resources", () -> storage.store(file));
                registerRollbackCleanup(stored.url());
                Resource resource = new Resource();
                resource.setCourseId(courseId);
                resource.setSectionId(sectionId);
                resource.setType(type);
                resource.setUrl(stored.url());
                resource.setSize(stored.size());
                return courses.createResource(resource, actor, admin);
            }, Resource::getId);
    }

    public ReceiptView lookup(long actor, boolean admin, String requestKey) {
        UUID key = parseKey(requestKey);
        var receipt = receipts.find(actor, key);
        if (receipt == null) return new ReceiptView(key.toString(), "UNCONFIRMED", null, null, null);
        Object result = resolve(receipt.resultKind(), receipt.resultId(), actor, admin);
        return new ReceiptView(key.toString(), result == null ? "RESULT_DELETED" : "COMPLETED",
            receipt.operation(), receipt.resultKind(), receipt.resultId());
    }

    private <T> Execution<T> execute(long actor, boolean admin, String requestKey, String operation, String kind,
                                      Runnable authorizeNew, Supplier<String> fingerprint,
                                      Supplier<T> create, Function<T, Long> resultId) {
        UUID key = parseKey(requestKey);
        return Objects.requireNonNull(transaction.execute(status -> {
            receipts.lock(actor, key);
            var receipt = receipts.find(actor, key);
            if (receipt != null) {
                if (!operation.equals(receipt.operation())) throw conflict();
                // A receipt is not a permission token. Check the current result before reading file bytes.
                Object current = resolve(receipt.resultKind(), receipt.resultId(), actor, admin);
                if (current == null) throw new BizException(410, "本次操作已完成，但创建的对象已删除，不能重复创建");
                if (!receipt.requestHash().equals(fingerprint.get())) throw conflict();
                @SuppressWarnings("unchecked") T replay = (T) current;
                return new Execution<>(replay, true);
            }
            authorizeNew.run();
            String hash = fingerprint.get();
            T created = create.get();
            Long id = resultId.apply(created);
            if (id == null) throw new IllegalStateException("Teaching create returned no result ID");
            receipts.insert(actor, key, operation, hash, kind, id);
            return new Execution<>(created, false);
        }));
    }

    private Object resolve(String kind, long id, long actor, boolean admin) {
        return switch (kind) {
            case "COURSE" -> {
                Course value = courseMapper.selectById(id);
                if (value != null) courses.assertCourseOwnedBy(id, actor, admin);
                yield value;
            }
            case "SECTION" -> {
                Section value = sectionMapper.selectById(id);
                if (value != null) courses.assertCourseOwnedBy(value.getCourseId(), actor, admin);
                yield value;
            }
            case "RESOURCE" -> {
                Resource value = resourceMapper.selectById(id);
                if (value != null) value = courses.getResource(id, actor, admin);
                yield value;
            }
            case "CLASSROOM" -> classrooms.findManagedClassroom(id, actor, admin);
            default -> throw new IllegalStateException("Unsupported teaching result kind");
        };
    }

    private Object courseInput(Course course, long actor, boolean admin, boolean withCover) {
        return Arrays.asList(course.getTitle(), course.getDescription(), withCover ? null : course.getCover(),
            course.getTags(), course.getTeacherId(),
            admin && course.getTeacherId() != null ? course.getTeacherId() : actor,
            course.getStatus(), course.getViewCount(), course.getEnrollCount(), course.getCreatedAt());
    }

    private Object fileInput(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BizException(400, "文件为空");
        MessageDigest digest = sha256();
        try (InputStream input = new DigestInputStream(file.getInputStream(), digest)) {
            input.transferTo(OutputStream.nullOutputStream());
        } catch (IOException failure) {
            throw new BizException(500, "无法读取上传文件，请保留本次请求后重试");
        }
        return Arrays.asList(file.getOriginalFilename(), file.getContentType(), file.getSize(),
            HexFormat.of().formatHex(digest.digest()));
    }

    private String hash(Object... fields) {
        try {
            return HexFormat.of().formatHex(sha256().digest(json.writeValueAsBytes(fields)));
        } catch (JsonProcessingException failure) {
            throw new IllegalArgumentException("Unable to fingerprint teaching input", failure);
        }
    }

    static UUID parseKey(String key) {
        if (key == null || !key.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new BizException(400, "请求身份格式无效，请重新打开原操作");
        }
        return UUID.fromString(key);
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private BizException conflict() {
        return new BizException(409, "本次请求身份已用于其他内容，请先核对原操作结果");
    }

    private void registerRollbackCleanup(String url) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                // UNKNOWN must retain the file: the database may actually have committed.
                if (status != STATUS_ROLLED_BACK) return;
                try {
                    storage.resolveOwnedRelativePathFromUrl(url).ifPresent(cleanup::enqueueRolledBackUpload);
                } catch (RuntimeException failure) {
                    log.warn("[TEACHING-WRITE] unable to enqueue rolled-back upload", failure);
                }
            }
        });
    }

    public record Execution<T>(T value, boolean replayed) { }
    public record ReceiptView(String requestKey, String state, String operation, String resultKind, Long resultId) { }
}
