package com.example.learning.modules.stt;
import lombok.Data;

import cn.xfyun.api.IatClient;
import cn.xfyun.model.response.iat.IatResponse;
import cn.xfyun.service.iat.AbstractIatWebSocketListener;
import com.example.learning.common.exception.BizException;
import okhttp3.Response;
import okhttp3.WebSocket;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class XfyunIatSttProvider implements SttProvider {

    private final SttConfig config;

    XfyunIatSttProvider(SttConfig config) {
        this.config = config;
    }

    @Override
    public SttTranscription transcribe(MultipartFile file) {
        CompletableFuture<String> future = new CompletableFuture<>();
        IatClient client = new IatClient.Builder()
            .signature(config.getAppId(), config.getApiKey(), config.getApiSecret())
            .hostUrl("https://" + config.getHost() + config.getPath())
            .language(config.getLanguage())
            .domain(config.getDomain())
            .accent(config.getAccent())
            .format(config.getFormat())
            .encoding("raw")
            .vad_eos(config.getVadEos())
            .callTimeout(config.getTimeoutSeconds(), TimeUnit.SECONDS)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(config.getTimeoutSeconds(), TimeUnit.SECONDS)
            .writeTimeout(config.getTimeoutSeconds(), TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build();
        try {
            client.send(new ByteArrayInputStream(file.getBytes()), new AbstractIatWebSocketListener() {
                @Override
                public void onSuccess(WebSocket webSocket, IatResponse response) {
                    String text = response != null && response.getData() != null && response.getData().getResult() != null
                        ? response.getData().getResult().getText().getText()
                        : "";
                    future.complete(text == null ? "" : text);
                }

                @Override
                public void onFail(WebSocket webSocket, Throwable t, Response response) {
                    future.completeExceptionally(new BizException(502,
                        "讯飞ASR调用失败: " + (t == null ? "unknown" : t.getMessage())));
                }
            });
            String text = future.get(config.getTimeoutSeconds() + 5L, TimeUnit.SECONDS);
            return new SttTranscription(text, false, estimateDurationSeconds(file.getSize()), file.getSize());
        } catch (TimeoutException e) {
            throw new BizException(504, "讯飞ASR调用超时");
        } catch (IOException e) {
            throw new BizException(400, "无法读取音频文件");
        } catch (Exception e) {
            Throwable cause = e.getCause();
            if (cause instanceof BizException bizException) {
                throw bizException;
            }
            throw new BizException(502, "讯飞ASR调用失败: " + (cause == null ? e.getMessage() : cause.getMessage()));
        } finally {
            client.closeWebsocket();
        }
    }

    @Override
    public boolean supportsRealtimeCancel() {
        return true;
    }

    private long estimateDurationSeconds(long size) {
        return Math.max(1L, size / 32000L);
    }
}
