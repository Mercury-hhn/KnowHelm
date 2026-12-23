<template>
  <div class="voice-input">
    <button
      type="button"
      class="voice-btn"
      :class="{ recording, busy }"
      :disabled="busy"
      :title="
        recording ? t('voiceInput.stopTitle') : t('voiceInput.startTitle')
      "
      @click="toggle"
    >
      <Loader2 v-if="busy" class="spin" :size="18" />
      <MicOff v-else-if="recording" :size="18" />
      <Mic v-else :size="18" />
    </button>
    <span v-if="recording" class="recording-indicator">
      {{ formatDuration(duration) }} · {{ t("voiceInput.recording") }}
    </span>
    <span v-else-if="busy" class="busy-indicator">{{
      t("voiceInput.transcribing")
    }}</span>
  </div>
</template>

<script setup>
import { ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { Mic, MicOff, Loader2 } from "lucide-vue-next";
import { ElMessage } from "element-plus";
import http from "@/api/http";
import { useAudioRecorder } from "@/hooks/useAudioRecorder";

const emit = defineEmits(["transcribed", "update:modelValue"]);
const props = defineProps({
  modelValue: { type: String, default: "" },
  append: { type: Boolean, default: true },
});

const { recording, duration, start, stop } = useAudioRecorder();
const { t } = useI18n();
const busy = ref(false);

async function toggle() {
  if (busy.value) return;
  if (!recording.value) {
    try {
      await start();
    } catch (err) {
      ElMessage.error(err.message || t("voiceInput.errors.startFailed"));
    }
    return;
  }
  // 停止并转写
  try {
    busy.value = true;
    const blob = await stop();
    if (!blob || blob.size === 0) {
      ElMessage.warning(t("voiceInput.errors.emptyAudio"));
      return;
    }
    const form = new FormData();
    form.append("file", blob, "voice.webm");
    const { data } = await http.post("/api/stt/transcribe", form, {
      headers: { "Content-Type": "multipart/form-data" },
    });
    const text = data?.data?.text || "";
    if (!text) {
      ElMessage.warning(t("voiceInput.errors.noText"));
      return;
    }
    emit("transcribed", text);
    if (props.append) {
      const merged = props.modelValue
        ? `${props.modelValue} ${text}`.trim()
        : text;
      emit("update:modelValue", merged);
    } else {
      emit("update:modelValue", text);
    }
    if (data?.data?.mock) {
      ElMessage.info(t("voiceInput.mockMode"));
    }
  } catch (err) {
    ElMessage.error(
      err?.response?.data?.message || t("voiceInput.errors.transcribeFailed"),
    );
  } finally {
    busy.value = false;
  }
}

function formatDuration(sec) {
  const m = Math.floor(sec / 60);
  const s = sec % 60;
  return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
}

watch(recording, (val) => {
  if (!val) duration.value = 0;
});
</script>

<style scoped>
.voice-input {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.voice-btn {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 1px solid rgba(var(--color-primary-rgb, 28, 90, 143), 0.25);
  background: var(--color-surface, #fff);
  color: var(--color-primary, #1c5a8f);
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  transition:
    background 0.2s,
    border-color 0.2s,
    color 0.2s,
    transform 0.2s;
}

.voice-btn:hover:not(:disabled) {
  background: rgba(var(--color-primary-rgb, 28, 90, 143), 0.08);
}

.voice-btn.recording {
  background: #ef4444;
  color: white;
  border-color: #ef4444;
  animation: pulse 1.2s ease-in-out infinite;
}

.voice-btn.busy {
  opacity: 0.7;
  cursor: wait;
}

.recording-indicator {
  color: #ef4444;
  font-size: 12px;
  font-weight: 500;
}

.busy-indicator {
  color: var(--color-text-secondary, #64748b);
  font-size: 12px;
}

.spin {
  animation: spin 1s linear infinite;
}

@media (prefers-reduced-motion: reduce) {
  .voice-btn {
    transition-property: background, border-color, color, box-shadow, opacity;
    transition-duration: var(--motion-duration-quick);
    transition-timing-function: ease-out;
  }

  .voice-btn.recording {
    animation: none;
    box-shadow: 0 0 0 3px rgba(239, 68, 68, 0.22);
  }

  .spin {
    animation: none;
  }
}

@keyframes pulse {
  0%,
  100% {
    box-shadow: 0 0 0 0 rgba(239, 68, 68, 0.5);
  }
  50% {
    box-shadow: 0 0 0 6px rgba(239, 68, 68, 0);
  }
}

@keyframes spin {
  from {
    transform: rotate(0);
  }
  to {
    transform: rotate(360deg);
  }
}
</style>
