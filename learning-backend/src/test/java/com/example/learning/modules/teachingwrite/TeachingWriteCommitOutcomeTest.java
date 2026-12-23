package com.example.learning.modules.teachingwrite;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.course.service.CourseCoverService;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TeachingWriteCommitOutcomeTest {
    @Test void unknownCommitOutcomeNeverDeletesThePossiblyCommittedFile() {
        var receipts = mock(TeachingWriteReceiptRepository.class);
        var courses = mock(CourseService.class);
        var storage = mock(FileStorageService.class);
        var cleanup = mock(DocumentFileCleanupService.class);
        Resource created = new Resource(); created.setId(41L);
        when(courses.createResource(any(), eq(7L), eq(false))).thenReturn(created);
        when(storage.store(any())).thenReturn(new FileStorageService.StoredFile(
            "/files/synthetic.txt", "synthetic.txt", 1L, "txt", "synthetic.txt"));
        var manager = new AbstractPlatformTransactionManager() {
            @Override protected Object doGetTransaction() { return new Object(); }
            @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
            @Override protected void doCommit(DefaultTransactionStatus status) {
                throw new TransactionSystemException("synthetic unknown commit outcome");
            }
            @Override protected void doRollback(DefaultTransactionStatus status) { }
        };
        manager.setRollbackOnCommitFailure(false);
        var service = new TeachingWriteService(receipts, manager, new ObjectMapper(), courses,
            mock(CourseCoverService.class), mock(ClassroomService.class), mock(CourseMapper.class),
            mock(SectionMapper.class), mock(ResourceMapper.class), storage, cleanup);
        var file = new MockMultipartFile("file", "synthetic.txt", "text/plain", new byte[] {1});
        assertThatThrownBy(() -> service.upload(UUID.randomUUID().toString(), file, 9L, null, "TEXT", 7L, false))
            .isInstanceOf(TransactionSystemException.class);
        verify(storage).store(file);
        verify(storage, never()).deleteByUrl(any());
        verify(storage, never()).resolveOwnedRelativePathFromUrl(any());
        verifyNoInteractions(cleanup);
    }

    @Test void invalidRequestIdentityFailsBeforeTransactionsOrFileReads() {
        assertThatThrownBy(() -> TeachingWriteService.parseKey("not-a-request-identity"))
            .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> TeachingWriteService.parseKey(null)).isInstanceOf(BizException.class);
    }
}
