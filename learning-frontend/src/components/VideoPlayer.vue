<template>
  <div class="video-player-container" ref="containerRef">
    <video
      ref="videoRef"
      class="video-js vjs-big-play-centered vjs-fluid"
      :poster="poster"
    >
      <source :src="src" :type="videoType" />
      <p class="vjs-no-js">
        {{ t("sharedComponents.videoPlayer.unsupported") }}
      </p>
    </video>

    <div v-if="showCustomControls" class="custom-controls">
      <div class="speed-control">
        <button type="button" class="control-btn" @click="toggleSpeedMenu">
          {{ playbackRate }}x
        </button>
        <div v-if="showSpeedMenu" class="speed-menu">
          <button
            type="button"
            v-for="rate in playbackRates"
            :key="rate"
            :class="{ active: playbackRate === rate }"
            @click="setPlaybackRate(rate)"
          >
            {{ rate }}x
          </button>
        </div>
      </div>

      <Transition name="fade">
        <div v-if="seekMessage" class="seek-message">
          {{ seekMessage }}
        </div>
      </Transition>
    </div>

    <div v-if="loading" class="loading-overlay">
      <div class="loading-spinner"></div>
      <p>{{ t("common.loading") }}</p>
    </div>
  </div>
</template>

<script setup>
import {
  ref,
  computed,
  onMounted,
  onBeforeUnmount,
  watch,
  nextTick,
} from "vue";
import { useI18n } from "vue-i18n";
import videojs from "video.js";
import "video.js/dist/video-js.css";

const props = defineProps({
  src: { type: String, required: true },
  poster: { type: String, default: "" },
  autoplay: { type: Boolean, default: false },
  startTime: { type: Number, default: 0 },
  resourceId: { type: [String, Number], default: null },
});

const emit = defineEmits([
  "ready",
  "play",
  "pause",
  "ended",
  "timeupdate",
  "progress-update",
  "error",
]);

const videoRef = ref(null);
const containerRef = ref(null);
const player = ref(null);
const loading = ref(true);
const showCustomControls = ref(true);
const showSpeedMenu = ref(false);
const playbackRate = ref(1);
const seekMessage = ref("");
const { t } = useI18n();

const playbackRates = [0.5, 0.75, 1, 1.25, 1.5, 1.75, 2];

const videoType = computed(() => {
  if (!props.src) return "video/mp4";
  const ext = props.src.split(".").pop()?.toLowerCase();
  const types = {
    mp4: "video/mp4",
    webm: "video/webm",
    ogg: "video/ogg",
    mov: "video/quicktime",
    avi: "video/x-msvideo",
  };
  return types[ext] || "video/mp4";
});

let seekTimeout = null;
let progressInterval = null;

const initPlayer = () => {
  if (!videoRef.value) return;

  player.value = videojs(videoRef.value, {
    controls: true,
    autoplay: props.autoplay,
    preload: "auto",
    fluid: true,
    responsive: true,
    playbackRates: playbackRates,
    controlBar: {
      children: [
        "playToggle",
        "volumePanel",
        "currentTimeDisplay",
        "timeDivider",
        "durationDisplay",
        "progressControl",
        "playbackRateMenuButton",
        "pictureInPictureToggle",
        "fullscreenToggle",
      ],
    },
    userActions: {
      hotkeys: true,
    },
  });

  player.value.on("ready", () => {
    loading.value = false;

    if (props.startTime > 0) {
      player.value.currentTime(props.startTime);
    }

    emit("ready", player.value);
  });

  player.value.on("play", () => {
    emit("play");
    startProgressTracking();
  });

  player.value.on("pause", () => {
    emit("pause");
    stopProgressTracking();
    emitProgress();
  });

  player.value.on("ended", () => {
    emit("ended");
    stopProgressTracking();
    emitProgress(true);
  });

  player.value.on("timeupdate", () => {
    emit("timeupdate", {
      currentTime: player.value.currentTime(),
      duration: player.value.duration(),
    });
  });

  player.value.on("ratechange", () => {
    playbackRate.value = player.value.playbackRate();
  });

  player.value.on("error", (e) => {
    loading.value = false;
    emit("error", e);
  });

  document.addEventListener("keydown", handleKeydown);
};

const startProgressTracking = () => {
  if (progressInterval) return;
  progressInterval = setInterval(() => {
    emitProgress();
  }, 10000);
};

const stopProgressTracking = () => {
  if (progressInterval) {
    clearInterval(progressInterval);
    progressInterval = null;
  }
};

const emitProgress = (completed = false) => {
  if (!player.value) return;

  const currentTime = player.value.currentTime();
  const duration = player.value.duration();

  if (duration > 0) {
    emit("progress-update", {
      resourceId: props.resourceId,
      currentTime,
      duration,
      completed: completed || currentTime / duration > 0.95,
    });
  }
};

const handleKeydown = (e) => {
  if (!player.value || !containerRef.value?.contains(document.activeElement))
    return;

  switch (e.key) {
    case " ":
    case "k":
      e.preventDefault();
      player.value.paused() ? player.value.play() : player.value.pause();
      break;
    case "ArrowLeft":
      e.preventDefault();
      seekRelative(-5);
      break;
    case "ArrowRight":
      e.preventDefault();
      seekRelative(5);
      break;
    case "j":
      e.preventDefault();
      seekRelative(-10);
      break;
    case "l":
      e.preventDefault();
      seekRelative(10);
      break;
    case "ArrowUp":
      e.preventDefault();
      adjustVolume(0.1);
      break;
    case "ArrowDown":
      e.preventDefault();
      adjustVolume(-0.1);
      break;
    case "f":
      e.preventDefault();
      player.value.isFullscreen()
        ? player.value.exitFullscreen()
        : player.value.requestFullscreen();
      break;
    case "m":
      e.preventDefault();
      player.value.muted(!player.value.muted());
      break;
  }
};

const seekRelative = (seconds) => {
  if (!player.value) return;

  const newTime = Math.max(
    0,
    Math.min(player.value.currentTime() + seconds, player.value.duration()),
  );
  player.value.currentTime(newTime);

  seekMessage.value =
    seconds > 0
      ? t("sharedComponents.videoPlayer.forward", { seconds })
      : t("sharedComponents.videoPlayer.backward", {
          seconds: Math.abs(seconds),
        });

  if (seekTimeout) clearTimeout(seekTimeout);
  seekTimeout = setTimeout(() => {
    seekMessage.value = "";
  }, 1000);
};

const adjustVolume = (delta) => {
  if (!player.value) return;
  const newVolume = Math.max(0, Math.min(1, player.value.volume() + delta));
  player.value.volume(newVolume);
};

const setPlaybackRate = (rate) => {
  if (player.value) {
    player.value.playbackRate(rate);
    playbackRate.value = rate;
  }
  showSpeedMenu.value = false;
};

const toggleSpeedMenu = () => {
  showSpeedMenu.value = !showSpeedMenu.value;
};

const play = () => player.value?.play();
const pause = () => player.value?.pause();
const seekTo = (time) => player.value?.currentTime(time);
const getCurrentTime = () => player.value?.currentTime() || 0;
const getDuration = () => player.value?.duration() || 0;

defineExpose({
  play,
  pause,
  seekTo,
  getCurrentTime,
  getDuration,
});

onMounted(() => {
  nextTick(() => {
    initPlayer();
  });
});

onBeforeUnmount(() => {
  stopProgressTracking();
  document.removeEventListener("keydown", handleKeydown);

  if (player.value) {
    player.value.dispose();
    player.value = null;
  }
});

watch(
  () => props.src,
  (newSrc) => {
    if (player.value && newSrc) {
      player.value.src({ src: newSrc, type: videoType.value });
      loading.value = true;
    }
  },
);
</script>

<style scoped>
.video-player-container {
  position: relative;
  width: 100%;
  background: #000;
  border-radius: 12px;
  overflow: hidden;
}

.video-js {
  width: 100%;
}

/* 自定义 Video.js 样式 */
:deep(.video-js) {
  font-family: inherit;
}

:deep(.video-js .vjs-big-play-button) {
  background: rgba(var(--color-primary-rgb), 0.9);
  border: none;
  border-radius: 50%;
  width: 80px;
  height: 80px;
  line-height: 80px;
  font-size: 40px;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  transition:
    background 0.2s,
    transform 0.2s;
}

:deep(.video-js .vjs-big-play-button:hover) {
  background: rgba(var(--color-secondary-rgb), 0.9);
  transform: translate(-50%, -50%) scale(1.1);
}

:deep(.video-js .vjs-control-bar) {
  background: linear-gradient(transparent, rgba(0, 0, 0, 0.7));
  height: 48px;
  padding: 0 8px;
}

:deep(.video-js .vjs-play-progress) {
  background: linear-gradient(
    90deg,
    var(--color-primary),
    var(--color-secondary)
  );
}

:deep(.video-js .vjs-slider) {
  background: rgba(255, 255, 255, 0.3);
}

:deep(.video-js .vjs-load-progress) {
  background: rgba(255, 255, 255, 0.4);
}

:deep(.video-js .vjs-time-control) {
  font-size: 13px;
  padding: 0 4px;
}

:deep(.video-js .vjs-playback-rate-value) {
  font-size: 13px;
}

/* 自定义控制栏 */
.custom-controls {
  position: absolute;
  top: 12px;
  right: 12px;
  z-index: 10;
}

.control-btn {
  background: rgba(0, 0, 0, 0.6);
  color: white;
  border: none;
  padding: 6px 12px;
  border-radius: 6px;
  font-size: 13px;
  cursor: pointer;
  transition: background 0.2s;
}

.control-btn:hover {
  background: rgba(var(--color-primary-rgb), 0.8);
}

.speed-control {
  position: relative;
}

.speed-menu {
  position: absolute;
  top: 100%;
  right: 0;
  margin-top: 4px;
  background: rgba(0, 0, 0, 0.9);
  border-radius: 8px;
  padding: 4px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.speed-menu button {
  background: transparent;
  color: white;
  border: none;
  padding: 8px 16px;
  border-radius: 4px;
  cursor: pointer;
  text-align: left;
  font-size: 13px;
  transition: background 0.2s;
}

.speed-menu button:hover {
  background: rgba(255, 255, 255, 0.1);
}

.speed-menu button.active {
  background: rgba(var(--color-primary-rgb), 0.5);
}

/* 快进快退消息 */
.seek-message {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  background: rgba(0, 0, 0, 0.8);
  color: white;
  padding: 12px 24px;
  border-radius: 8px;
  font-size: 18px;
  font-weight: 500;
  pointer-events: none;
}

/* 加载遮罩 */
.loading-overlay {
  position: absolute;
  inset: 0;
  background: rgba(0, 0, 0, 0.8);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: white;
  gap: 16px;
}

.loading-spinner {
  width: 48px;
  height: 48px;
  border: 4px solid rgba(255, 255, 255, 0.2);
  border-top-color: var(--color-primary);
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* 动画 */
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.3s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

/* 响应式 */
@media (max-width: 768px) {
  :deep(.video-js .vjs-big-play-button) {
    width: 60px;
    height: 60px;
    line-height: 60px;
    font-size: 30px;
  }

  :deep(.video-js .vjs-control-bar) {
    height: 40px;
  }
}
</style>
