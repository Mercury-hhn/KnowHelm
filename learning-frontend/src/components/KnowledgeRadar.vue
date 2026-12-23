<template>
  <div class="knowledge-radar">
    <div class="radar-header">
      <h3>
        <Target :size="20" />
        {{ t("knowledgeRadar.title") }}
      </h3>
      <div class="legend">
        <span class="legend-item user">
          <span class="dot"></span>
          {{ t("knowledgeRadar.legend.mine") }}
        </span>
        <span class="legend-item avg">
          <span class="dot"></span>
          {{ t("knowledgeRadar.legend.average") }}
        </span>
      </div>
    </div>

    <div class="radar-container">
      <canvas ref="canvasRef"></canvas>
    </div>

    <div class="radar-stats" v-if="stats">
      <div class="stat-item" v-for="(item, index) in detailStats" :key="index">
        <div class="stat-label">{{ item.label }}</div>
        <div class="stat-bar">
          <div
            class="stat-fill"
            :style="{
              '--stat-scale': item.value / 100,
              background: getBarColor(item.value),
            }"
          ></div>
        </div>
        <div class="stat-value">{{ item.value }}%</div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, watch, onBeforeUnmount } from "vue";
import { useI18n } from "vue-i18n";
import { Target } from "lucide-vue-next";
import http from "@/api/http";
import notify from "@/utils/notify";

const props = defineProps({
  courseId: { type: [String, Number], default: null },
});

const canvasRef = ref(null);
const radarData = ref(null);
const loading = ref(false);
const { t } = useI18n();
let chartInstance = null;
let ChartLib = null;
let transparencyMediaQuery = null;

const ensureChart = async () => {
  if (!ChartLib) {
    const module = await import("chart.js/auto");
    ChartLib = module.default;
  }
  return ChartLib;
};

const stats = computed(() => radarData.value);

const detailStats = computed(() => {
  if (!radarData.value) return [];
  return radarData.value.labels.map((label, index) => ({
    label,
    value: radarData.value.userData[index] || 0,
  }));
});

const getBarColor = (value) => {
  if (value >= 80) return "var(--color-success)";
  if (value >= 60) return "var(--color-primary)";
  if (value >= 40) return "var(--color-warning)";
  return "var(--color-danger)";
};

const resolveCssVar = (name, fallback = "") => {
  if (typeof window === "undefined") return fallback;
  const value = window
    .getComputedStyle(document.documentElement)
    .getPropertyValue(name)
    .trim();
  return value || fallback;
};

const parseRgbTriplet = (value) => {
  const parts = String(value || "")
    .split(",")
    .map((item) => Number(item.trim()))
    .filter((num) => Number.isFinite(num));
  if (parts.length < 3) return null;
  return { r: parts[0], g: parts[1], b: parts[2] };
};

const hexToRgb = (hex) => {
  const raw = String(hex || "")
    .trim()
    .replace("#", "");
  if (!raw) return null;
  if (raw.length === 3) {
    const r = parseInt(raw[0] + raw[0], 16);
    const g = parseInt(raw[1] + raw[1], 16);
    const b = parseInt(raw[2] + raw[2], 16);
    return Number.isFinite(r) && Number.isFinite(g) && Number.isFinite(b)
      ? { r, g, b }
      : null;
  }
  if (raw.length !== 6) return null;
  const r = parseInt(raw.slice(0, 2), 16);
  const g = parseInt(raw.slice(2, 4), 16);
  const b = parseInt(raw.slice(4, 6), 16);
  return Number.isFinite(r) && Number.isFinite(g) && Number.isFinite(b)
    ? { r, g, b }
    : null;
};

const cssColorToRgb = (value) => {
  const raw = String(value || "").trim();
  if (!raw) return null;
  if (raw.startsWith("#")) return hexToRgb(raw);
  const m = raw.match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)/i);
  if (!m) return null;
  return { r: Number(m[1]), g: Number(m[2]), b: Number(m[3]) };
};

const rgba = (rgb, alpha) => `rgba(${rgb.r}, ${rgb.g}, ${rgb.b}, ${alpha})`;
const reducedTransparencyQuery = "(prefers-reduced-transparency: reduce)";

const getTransparencyMediaQuery = () => {
  if (
    typeof window === "undefined" ||
    typeof window.matchMedia !== "function"
  ) {
    return null;
  }
  transparencyMediaQuery ||= window.matchMedia(reducedTransparencyQuery);
  return transparencyMediaQuery;
};

const prefersReducedTransparency = () =>
  getTransparencyMediaQuery()?.matches === true;

const tooltipSurface = () =>
  prefersReducedTransparency()
    ? {
        backgroundColor: "#ffffff",
        borderColor: "#d7e2ec",
        borderWidth: 1,
        titleColor: "#1e293b",
        bodyColor: "#1e293b",
      }
    : {
        backgroundColor: "rgba(255,255,255,0.96)",
        borderColor: "#d7e2ec",
        borderWidth: 1,
        titleColor: "#1e293b",
        bodyColor: "#1e293b",
      };

const loadRadarData = async () => {
  loading.value = true;
  try {
    const params = props.courseId ? { courseId: props.courseId } : {};
    const { data } = await http.get("/api/stats/knowledge-radar", { params });
    radarData.value = data.data;
    await updateChart();
  } catch (err) {
    console.error("[KnowledgeRadar] load failed:", err);
    radarData.value = null;
    if (chartInstance) {
      chartInstance.destroy();
      chartInstance = null;
    }
    notify.warning(
      err?.response?.data?.msg || t("knowledgeRadar.messages.loadFailed"),
    );
  } finally {
    loading.value = false;
  }
};

const updateChart = async () => {
  if (!canvasRef.value || !radarData.value) return;
  const Chart = await ensureChart();

  const ctx = canvasRef.value.getContext("2d");

  if (chartInstance) {
    chartInstance.destroy();
  }

  const primaryRgb = parseRgbTriplet(
    resolveCssVar("--color-primary-rgb", "37, 99, 235"),
  ) || { r: 37, g: 99, b: 235 };
  const mutedColor = resolveCssVar("--color-text-muted", "#9ca3af");
  const textColor = resolveCssVar("--color-text", "#374151");
  const borderRgb = cssColorToRgb(
    resolveCssVar("--color-border", "#e2e8f0"),
  ) || { r: 226, g: 232, b: 240 };

  chartInstance = new Chart(ctx, {
    type: "radar",
    data: {
      labels: radarData.value.labels,
      datasets: [
        {
          label: t("knowledgeRadar.datasets.mine"),
          data: radarData.value.userData,
          backgroundColor: rgba(primaryRgb, 0.18),
          borderColor: rgba(primaryRgb, 0.95),
          borderWidth: 2,
          pointBackgroundColor: rgba(primaryRgb, 0.95),
          pointBorderColor: "#fff",
          pointHoverBackgroundColor: "#fff",
          pointHoverBorderColor: rgba(primaryRgb, 0.95),
        },
        {
          label: t("knowledgeRadar.datasets.average"),
          data: radarData.value.avgData,
          backgroundColor: "rgba(255, 255, 255, 0.8)",
          borderColor: "rgba(156, 163, 175, 0.6)",
          borderWidth: 1,
          borderDash: [5, 5],
          pointBackgroundColor: "rgba(156, 163, 175, 0.6)",
          pointBorderColor: "#fff",
          pointRadius: 3,
        },
      ],
    },
    options: {
      responsive: true,
      maintainAspectRatio: true,
      plugins: {
        legend: {
          display: false,
        },
        tooltip: {
          ...tooltipSurface(),
          padding: 12,
          cornerRadius: 8,
          callbacks: {
            label: (context) => {
              return `${context.dataset.label}: ${context.raw}%`;
            },
          },
        },
      },
      scales: {
        r: {
          min: 0,
          max: 100,
          ticks: {
            stepSize: 20,
            backdropColor: "transparent",
            color: mutedColor,
            font: { size: 10 },
          },
          grid: {
            color: rgba(borderRgb, 0.6),
          },
          angleLines: {
            color: rgba(borderRgb, 0.6),
          },
          pointLabels: {
            color: textColor,
            font: {
              size: 12,
              weight: "500",
            },
          },
        },
      },
    },
  });
};

watch(
  () => props.courseId,
  () => {
    void loadRadarData();
  },
);

const handleTransparencyPreferenceChange = () => {
  void updateChart();
};

onMounted(() => {
  void loadRadarData();
  getTransparencyMediaQuery()?.addEventListener?.(
    "change",
    handleTransparencyPreferenceChange,
  );
});

onBeforeUnmount(() => {
  transparencyMediaQuery?.removeEventListener?.(
    "change",
    handleTransparencyPreferenceChange,
  );
  transparencyMediaQuery = null;
  if (chartInstance) {
    chartInstance.destroy();
    chartInstance = null;
  }
});
</script>

<style scoped>
.knowledge-radar {
  background: var(--color-surface);
  border-radius: 16px;
  padding: 24px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.06);
}

.radar-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.radar-header h3 {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 1.1rem;
  font-weight: 600;
}

.radar-header h3 svg {
  color: var(--color-primary);
}

.legend {
  display: flex;
  gap: 16px;
}

.legend-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 0.85rem;
  color: var(--color-muted);
}

.legend-item .dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
}

.legend-item.user .dot {
  background: rgb(var(--color-primary-rgb));
}

.legend-item.avg .dot {
  background: rgba(156, 163, 175, 0.6);
}

.radar-container {
  max-width: 350px;
  margin: 0 auto;
}

/* 详细统计 */
.radar-stats {
  margin-top: 24px;
  padding-top: 20px;
  border-top: 1px solid var(--color-border);
}

.stat-item {
  display: grid;
  grid-template-columns: 80px 1fr 50px;
  gap: 12px;
  align-items: center;
  margin-bottom: 12px;
}

.stat-label {
  font-size: 0.85rem;
  color: var(--color-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.stat-bar {
  height: 8px;
  background: var(--color-bg-alt);
  border-radius: 4px;
  overflow: hidden;
}

.stat-fill {
  height: 100%;
  width: 100%;
  border-radius: 4px;
  transform-origin: left center;
  transform: scaleX(var(--stat-scale, 0));
  transition: transform 0.5s ease;
}

.stat-value {
  font-size: 0.85rem;
  font-weight: 600;
  color: var(--color-text);
  text-align: right;
}

/* 响应式 */
@media (max-width: 768px) {
  .radar-header {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }

  .stat-item {
    grid-template-columns: 60px 1fr 40px;
  }

  .stat-label {
    font-size: 0.8rem;
  }
}
</style>
