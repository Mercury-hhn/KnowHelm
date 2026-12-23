<template>
  <div v-if="source" class="protected-audio">
    <audio
      ref="audioEl"
      v-bind="$attrs"
      class="protected-audio__native"
      :src="source"
      @error="emit('load-error', $event)"
      @loadedmetadata="handleMetadata"
      @timeupdate="handleTimeUpdate"
      @play="playing = true"
      @pause="playing = false"
      @ended="handleEnded"
    ></audio>

    <button
      type="button"
      class="protected-audio__play"
      :aria-label="playing ? 'Pause' : 'Play'"
      @click="togglePlay"
    >
      <Pause v-if="playing" :size="16" aria-hidden="true" />
      <Play v-else :size="16" aria-hidden="true" />
    </button>

    <div class="protected-audio__seek">
      <input
        type="range"
        class="protected-audio__range"
        min="0"
        :max="duration > 0 ? duration : 100"
        step="0.1"
        :value="currentTime"
        :disabled="duration <= 0"
        aria-label="Seek"
        @input="handleSeek"
      />
      <div class="protected-audio__times tabular-nums">
        <span>{{ formatTime(currentTime) }}</span>
        <span>{{ formatTime(duration) }}</span>
      </div>
    </div>

    <div class="protected-audio__controls">
      <button
        type="button"
        class="protected-audio__step"
        aria-label="Back 15 seconds"
        @click="skip(-15)"
      >
        -15s
      </button>
      <button
        type="button"
        class="protected-audio__step"
        aria-label="Forward 15 seconds"
        @click="skip(15)"
      >
        +15s
      </button>
      <button
        type="button"
        class="protected-audio__rate tabular-nums"
        aria-label="Playback speed"
        @click="cycleRate"
      >
        {{ rateLabel }}
      </button>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch } from "vue";
import { Pause, Play } from "lucide-vue-next";
import { loadProtectedAsset } from "../utils/protectedAsset";

defineOptions({ inheritAttrs: false });
const props = defineProps({ src: { type: String, default: "" } });
const emit = defineEmits(["load-error"]);

const RATES = [1, 1.25, 1.5, 2, 0.75];

const source = ref("");
const revision = ref(0);
const audioEl = ref(null);
const playing = ref(false);
const currentTime = ref(0);
const duration = ref(0);
const rateIndex = ref(0);

const rateLabel = computed(() => {
  const rate = RATES[rateIndex.value] || 1;
  return `${rate}x`;
});

const formatTime = (value) => {
  const sec = Number(value);
  if (!Number.isFinite(sec) || sec < 0) return "00:00";
  const m = Math.floor(sec / 60);
  const s = Math.floor(sec % 60);
  return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
};

const handleMetadata = () => {
  if (!audioEl.value) return;
  const d = audioEl.value.duration;
  duration.value = Number.isFinite(d) && d > 0 ? d : 0;
  audioEl.value.playbackRate = RATES[rateIndex.value] || 1;
};

const handleTimeUpdate = () => {
  if (!audioEl.value) return;
  currentTime.value = audioEl.value.currentTime || 0;
};

const handleEnded = () => {
  playing.value = false;
  currentTime.value = 0;
};

const togglePlay = () => {
  const el = audioEl.value;
  if (!el) return;
  if (el.paused) {
    void el.play?.()?.catch?.(() => {});
  } else {
    el.pause?.();
  }
};

const handleSeek = (event) => {
  const el = audioEl.value;
  if (!el) return;
  const next = Number(event.target.value);
  if (Number.isFinite(next)) {
    el.currentTime = next;
    currentTime.value = next;
  }
};

const skip = (delta) => {
  const el = audioEl.value;
  if (!el) return;
  const limit = duration.value > 0 ? duration.value : Math.max(0, (el.currentTime || 0) + Math.abs(delta));
  const next = Math.max(0, Math.min(limit, (el.currentTime || 0) + delta));
  el.currentTime = next;
  currentTime.value = next;
};

const cycleRate = () => {
  rateIndex.value = (rateIndex.value + 1) % RATES.length;
  if (audioEl.value) {
    audioEl.value.playbackRate = RATES[rateIndex.value] || 1;
  }
};

const retry = () => {
  revision.value++;
};
defineExpose({ retry });

const load = async ([value], _previous, onCleanup) => {
  let active = true;
  let revoke = () => {};
  onCleanup(() => {
    active = false;
    revoke();
  });
  source.value = "";
  playing.value = false;
  currentTime.value = 0;
  duration.value = 0;
  if (!value) return;
  try {
    const asset = await loadProtectedAsset(value);
    if (!active) {
      asset.revoke();
      return;
    }
    source.value = asset.url;
    revoke = asset.revoke;
  } catch (error) {
    if (active) {
      source.value = "";
      emit("load-error", error);
    }
  }
};
watch([() => props.src, revision], load, { immediate: true });
</script>

<style scoped>
.protected-audio {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  min-width: 0;
}

.protected-audio__native {
  position: absolute;
  width: 1px;
  height: 1px;
  opacity: 0;
  pointer-events: none;
}

.protected-audio__play {
  width: 36px;
  height: 36px;
  flex: 0 0 36px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 0;
  border-radius: 50%;
  background: var(--color-primary);
  color: var(--text-inverse);
  cursor: pointer;
  transition: opacity var(--transition-fast);
}

.protected-audio__play:hover {
  opacity: 0.92;
}

.protected-audio__seek {
  flex: 1 1 auto;
  min-width: 0;
  display: grid;
  gap: 4px;
}

.protected-audio__range {
  width: 100%;
  height: 4px;
  margin: 0;
  accent-color: var(--color-primary);
  cursor: pointer;
}

.protected-audio__times {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  line-height: 1.2;
  color: var(--text-tertiary);
}

.protected-audio__controls {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.protected-audio__step,
.protected-audio__rate {
  min-height: 28px;
  padding: 0 8px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-1);
  color: var(--text-secondary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
}

.protected-audio__rate {
  color: var(--color-primary);
  font-weight: 600;
}

@media (max-width: 640px), (pointer: coarse) {
  .protected-audio {
    flex-wrap: wrap;
  }

  .protected-audio__play {
    width: 44px;
    height: 44px;
    flex-basis: 44px;
  }

  .protected-audio__step,
  .protected-audio__rate {
    min-height: 36px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .protected-audio__play {
    transition: none;
  }
}
</style>
