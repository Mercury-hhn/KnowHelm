package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.ai.chat.model.ChatModel;

import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AiModelInvokerSwitchTest {
    @SuppressWarnings("unchecked")
    @Test
    void disabledRejectsBeforeMockCapabilityAndTaskSubmission() {
        AdminSettingsService settings = mock(AdminSettingsService.class);
        doThrow(new BizException(503, "disabled")).when(settings).requireAiEnabled();
        ObjectProvider<ChatModel> models = mock(ObjectProvider.class);
        Callable<String> task = mock(Callable.class);
        AiModelInvoker invoker = new AiModelInvoker(models, true, 1000, settings);
        try {
            assertThatThrownBy(() -> invoker.ensureCapability("test")).isInstanceOf(BizException.class);
            assertThatThrownBy(invoker::ensureModel).isInstanceOf(BizException.class);
            assertThatThrownBy(() -> invoker.callWithTimeout(task)).isInstanceOf(BizException.class);
            verifyNoInteractions(task);
        } finally {
            invoker.shutdown();
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void disablingBeforeWorkerExecutesPreserves503AndDoesNotRunTask() {
        AdminSettingsService settings = mock(AdminSettingsService.class);
        doNothing().doThrow(new BizException(503, "disabled")).when(settings).requireAiEnabled();
        ObjectProvider<ChatModel> models = mock(ObjectProvider.class);
        Callable<String> task = mock(Callable.class);
        AiModelInvoker invoker = new AiModelInvoker(models, false, 1000, settings);
        try {
            assertThatThrownBy(() -> invoker.callWithTimeout(task))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(503));
            verifyNoInteractions(task);
        } finally {
            invoker.shutdown();
        }
    }
}
