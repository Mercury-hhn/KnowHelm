import { ref, onUnmounted } from "vue";
import { translate as t } from "../i18n";

/**
 * 简易音频录制 hook：基于 MediaRecorder + getUserMedia。
 * 录音结束后返回 Blob，调用方负责上传并转写。
 */
export function useAudioRecorder() {
  const recording = ref(false);
  const duration = ref(0);
  const error = ref(null);
  let mediaRecorder = null;
  let mediaStream = null;
  let chunks = [];
  let timerId = null;

  const start = async () => {
    error.value = null;
    chunks = [];
    duration.value = 0;
    try {
      if (!navigator?.mediaDevices?.getUserMedia) {
        throw new Error(t("voiceInput.errors.unsupported"));
      }
      mediaStream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const mimeType = MediaRecorder.isTypeSupported("audio/webm")
        ? "audio/webm"
        : MediaRecorder.isTypeSupported("audio/mp4")
          ? "audio/mp4"
          : "";
      mediaRecorder = mimeType
        ? new MediaRecorder(mediaStream, { mimeType })
        : new MediaRecorder(mediaStream);
      mediaRecorder.ondataavailable = (e) => {
        if (e.data && e.data.size > 0) chunks.push(e.data);
      };
      mediaRecorder.start();
      recording.value = true;
      timerId = setInterval(() => {
        duration.value += 1;
      }, 1000);
    } catch (err) {
      error.value = err.message || t("voiceInput.errors.startFailed");
      cleanup();
      throw err;
    }
  };

  const stop = () => {
    return new Promise((resolve, reject) => {
      if (!mediaRecorder || mediaRecorder.state === "inactive") {
        resolve(null);
        return;
      }
      mediaRecorder.onstop = () => {
        const blob = new Blob(chunks, {
          type: mediaRecorder.mimeType || "audio/webm",
        });
        cleanup();
        resolve(blob);
      };
      mediaRecorder.onerror = (err) => {
        cleanup();
        reject(err);
      };
      try {
        mediaRecorder.stop();
      } catch (err) {
        cleanup();
        reject(err);
      }
    });
  };

  const cleanup = () => {
    recording.value = false;
    if (timerId) {
      clearInterval(timerId);
      timerId = null;
    }
    if (mediaStream) {
      mediaStream.getTracks().forEach((t) => t.stop());
      mediaStream = null;
    }
    mediaRecorder = null;
  };

  onUnmounted(cleanup);

  return { recording, duration, error, start, stop };
}
