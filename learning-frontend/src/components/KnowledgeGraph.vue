<template>
  <div class="knowledge-graph">
    <div class="graph-header">
      <h3>
        <Share2 :size="20" />
        {{ t("knowledgeGraph.title") }}
      </h3>
      <div class="graph-controls">
        <div
          class="graph-zoom-group"
          role="group"
          :aria-label="t('knowledgeGraph.title')"
        >
          <button
            type="button"
            class="graph-tool-btn"
            :aria-label="t('knowledgeGraph.controls.zoomIn')"
            :title="t('knowledgeGraph.controls.zoomIn')"
            @click="zoomIn"
          >
            <ZoomIn :size="16" />
          </button>
          <button
            type="button"
            class="graph-tool-btn"
            :aria-label="t('knowledgeGraph.controls.zoomOut')"
            :title="t('knowledgeGraph.controls.zoomOut')"
            @click="zoomOut"
          >
            <ZoomOut :size="16" />
          </button>
          <button
            type="button"
            class="graph-tool-btn"
            :aria-label="t('knowledgeGraph.controls.resetZoom')"
            :title="t('knowledgeGraph.controls.resetZoom')"
            @click="resetZoom"
          >
            <RefreshCw :size="16" />
          </button>
        </div>
        <button
          type="button"
          role="switch"
          :aria-checked="showLabels"
          class="graph-label-toggle"
          :class="{ 'is-active': showLabels }"
          @click="showLabels = !showLabels"
        >
          <span class="graph-switch-track" aria-hidden="true">
            <span class="graph-switch-thumb"></span>
          </span>
          <span>{{ t("knowledgeGraph.toggleLabels") }}</span>
        </button>
      </div>
    </div>

    <div class="graph-workspace">
      <div
        ref="graphContainer"
        class="graph-container"
        :class="{ loading: loading }"
      >
        <div v-if="availableTypes.length > 1" class="graph-filter-bar">
          <button
            type="button"
            class="graph-filter-chip"
            :class="{ 'is-active': activeType === 'ALL' }"
            @click="setTypeFilter('ALL')"
          >
            {{ t("knowledgeGraph.filters.all") }}
          </button>
          <button
            v-for="typeKey in availableTypes"
            :key="typeKey"
            type="button"
            class="graph-filter-chip"
            :class="{ 'is-active': activeType === typeKey }"
            @click="setTypeFilter(typeKey)"
          >
            <span
              class="graph-filter-dot"
              :style="{ background: getNodeFill(typeKey) }"
              aria-hidden="true"
            ></span>
            <span>{{ getNodeTypeLabel(typeKey) }}</span>
          </button>
        </div>
        <svg ref="svgRef" class="graph-svg"></svg>

        <div v-if="loading" class="graph-loading">
          <Loader2 class="is-loading" :size="20" />
          <span>{{ t("knowledgeGraph.loading") }}</span>
        </div>

        <div v-if="!loading && graphError" class="graph-empty">
          <el-empty :description="graphError" />
        </div>

        <div v-else-if="!loading && nodes.length === 0" class="graph-empty">
          <el-empty :description="t('knowledgeGraph.empty')" />
        </div>
      </div>

      <!-- 节点详情（内联侧边栏，不遮罩画布） -->
      <aside
        v-if="detailVisible && selectedNode"
        class="graph-detail-panel"
        :aria-label="t('knowledgeGraph.detail.title')"
      >
        <div class="graph-detail-panel__head">
          <h4 class="graph-detail-panel__title">
            {{ selectedNode.name || t("knowledgeGraph.detail.title") }}
          </h4>
          <button
            type="button"
            class="graph-detail-panel__close"
            :aria-label="t('common.close')"
            :title="t('common.close')"
            @click="closeDetail"
          >
            <X :size="16" />
          </button>
        </div>

        <div class="node-detail">
          <div class="detail-meta-row">
            <span class="label">{{ t("knowledgeGraph.detail.type") }}</span>
            <span class="detail-type-badge">
              <span
                class="detail-type-badge__dot"
                :style="{ background: getNodeFill(selectedNode.type) }"
                aria-hidden="true"
              ></span>
              <span>{{ getNodeTypeLabel(selectedNode.type) }}</span>
            </span>
          </div>
          <div v-if="selectedNode.description" class="detail-item">
            <span class="label">{{
              t("knowledgeGraph.detail.description")
            }}</span>
            <p>{{ selectedNode.description }}</p>
          </div>

          <div v-if="courseId" class="detail-item">
            <span class="label">{{ t("knowledgeGraph.detail.entry") }}</span>
            <div class="jump-actions">
              <el-button
                v-if="selectedNode.resourceId"
                size="small"
                type="primary"
                class="jump-action-btn"
                @click="jumpToResource"
              >
                {{ t("knowledgeGraph.detail.openResource") }}
              </el-button>
              <el-button
                v-if="selectedNode.sectionId"
                size="small"
                :type="selectedNode.resourceId ? '' : 'primary'"
                class="jump-action-btn"
                @click="jumpToSection"
              >
                {{ t("knowledgeGraph.detail.locateSection") }}
              </el-button>
              <el-button
                size="small"
                plain
                class="jump-action-btn jump-action-ai"
                @click="askAssistantAboutNode"
              >
                {{ t("knowledgeGraph.detail.askAssistant") }}
              </el-button>
            </div>
            <p
              v-if="!selectedNode.sectionId && !selectedNode.resourceId"
              class="jump-muted"
            >
              {{ t("knowledgeGraph.detail.unbound") }}
            </p>
          </div>

          <div v-if="selectedRelations.length" class="detail-item">
            <span class="label">{{
              t("knowledgeGraph.detail.relations")
            }}</span>
            <div class="relation-list">
              <button
                v-for="rel in selectedRelations"
                :key="rel.id"
                type="button"
                class="relation-item"
                @click="focusNode(rel.id)"
              >
                <span class="relation-item__main">
                  <ChevronRight :size="16" />
                  <span class="relation-item__name">{{ rel.name }}</span>
                </span>
                <el-tag size="small" type="info">{{
                  getNodeTypeLabel(rel.type)
                }}</el-tag>
              </button>
            </div>
          </div>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, watch, nextTick } from "vue";
import { useI18n } from "vue-i18n";
import { useRouter } from "vue-router";
import {
  Share2,
  ZoomIn,
  ZoomOut,
  RefreshCw,
  Loader2,
  ChevronRight,
  X,
} from "lucide-vue-next";
import { ElMessage } from "element-plus";
import http from "@/api/http";

const props = defineProps({
  courseId: {
    type: Number,
    default: null,
  },
  data: {
    type: Object,
    default: () => ({ nodes: [], links: [] }),
  },
});

const emit = defineEmits(["node-click", "jump"]);
const { t } = useI18n();
const router = useRouter();

const activeType = ref("ALL");
const availableTypes = computed(() => {
  const seen = new Set();
  for (const node of nodes.value || []) {
    const key = normalizeNodeType(node?.type);
    if (key) seen.add(key);
  }
  return Array.from(seen);
});

const applyNeighborhoodHighlight = (focusedId) => {
  if (!g) return;
  if (!focusedId) {
    g.selectAll(".node").attr("opacity", 1);
    g.selectAll(".link").attr("opacity", 0.65);
    g.selectAll(".link-label").attr("opacity", 0.85);
    return;
  }
  const idStr = String(focusedId);
  const neighbors = new Set([idStr]);
  for (const link of links.value || []) {
    const src = String(link?.source?.id ?? link?.source ?? "");
    const tgt = String(link?.target?.id ?? link?.target ?? "");
    if (src === idStr) neighbors.add(tgt);
    if (tgt === idStr) neighbors.add(src);
  }
  g.selectAll(".node").attr("opacity", (d) =>
    neighbors.has(String(d?.id)) ? 1 : 0.22,
  );
  g.selectAll(".link").attr("opacity", (d) => {
    const src = String(d?.source?.id ?? d?.source ?? "");
    const tgt = String(d?.target?.id ?? d?.target ?? "");
    return src === idStr || tgt === idStr ? 0.95 : 0.12;
  });
  g.selectAll(".link-label").attr("opacity", (d) => {
    const src = String(d?.source?.id ?? d?.source ?? "");
    const tgt = String(d?.target?.id ?? d?.target ?? "");
    return src === idStr || tgt === idStr ? 1 : 0.12;
  });
};

const setTypeFilter = (typeKey) => {
  activeType.value = typeKey;
  if (!g) return;
  if (typeKey === "ALL") {
    applyNeighborhoodHighlight(null);
    return;
  }
  g.selectAll(".node").attr("opacity", (d) =>
    normalizeNodeType(d?.type) === typeKey ? 1 : 0.2,
  );
  g.selectAll(".link").attr("opacity", 0.15);
  g.selectAll(".link-label").attr("opacity", 0.15);
};

const askAssistantAboutNode = () => {
  const name = selectedNode.value?.name;
  if (!name) return;
  void router.push({
    path: "/assistant",
    query: {
      ...(props.courseId ? { courseId: String(props.courseId) } : {}),
      prompt: t("knowledgeGraph.detail.askPrompt", { name }),
    },
  });
};

const jumpToSection = () => {
  const sectionId = selectedNode.value?.sectionId;
  if (!props.courseId || !sectionId) return;
  emit("jump", {
    courseId: props.courseId,
    sectionId,
    resourceId: null,
  });
};

const jumpToResource = () => {
  const resourceId = selectedNode.value?.resourceId;
  if (!props.courseId || !resourceId) return;
  emit("jump", {
    courseId: props.courseId,
    sectionId: selectedNode.value?.sectionId || null,
    resourceId,
  });
};

const graphContainer = ref(null);
const svgRef = ref(null);
const loading = ref(false);
const showLabels = ref(true);
const detailVisible = ref(false);
const selectedNode = ref(null);
const graphError = ref("");

const nodes = ref([]);
const links = ref([]);

let svg = null;
let simulation = null;
let zoomBehavior = null;
let g = null;
let resizeObserver = null;
let d3Lib = null;

const REDUCED_MOTION_QUERY = "(prefers-reduced-motion: reduce)";

const prefersReducedMotion = () => {
  if (
    typeof window === "undefined" ||
    typeof window.matchMedia !== "function"
  ) {
    return false;
  }
  return window.matchMedia(REDUCED_MOTION_QUERY).matches;
};

const ensureD3 = async () => {
  if (!d3Lib) {
    d3Lib = await import("d3");
  }
  return d3Lib;
};

const normalizeNodeType = (type) =>
  String(type || "")
    .trim()
    .toLowerCase();

const resolveThemeColor = (varName, fallback) => {
  if (typeof window === "undefined") {
    return fallback;
  }
  try {
    const value = window
      .getComputedStyle(document.documentElement)
      .getPropertyValue(varName);
    return String(value || "").trim() || fallback;
  } catch {
    return fallback;
  }
};

const nodeColorTokens = {
  concept: ["--color-primary", "#2563EB"],
  theorem: ["--color-secondary", "#4F46E5"],
  formula: ["--color-info", "#06B6D4"],
  example: ["--color-success", "#10B981"],
  definition: ["--color-accent", "#F97316"],
  skill: ["--color-success", "#10B981"],
  topic: ["--color-warning", "#F59E0B"],
  default: ["--color-text-muted", "#94A3B8"],
};

const getNodeFill = (type) => {
  const normalized = normalizeNodeType(type);
  const token = nodeColorTokens[normalized] || nodeColorTokens.default;
  return resolveThemeColor(token[0], token[1]);
};

const clearGraph = () => {
  if (simulation) {
    simulation.stop();
    simulation = null;
  }
  svg = null;
  zoomBehavior = null;
  g = null;
  if (svgRef.value && d3Lib) {
    d3Lib.select(svgRef.value).selectAll("*").remove();
  }
};

const applyGraphData = (graphData) => {
  nodes.value = Array.isArray(graphData?.nodes) ? graphData.nodes : [];
  links.value = Array.isArray(graphData?.links) ? graphData.links : [];
};

const renderGraph = () => {
  nextTick(() => {
    void (async () => {
      await ensureD3();
      if (!nodes.value.length) {
        clearGraph();
        return;
      }
      if (simulation) {
        simulation.nodes(nodes.value);
        simulation.force("link").links(links.value);
        simulation.alpha(1).restart();
        await updateGraph();
        return;
      }
      await initGraph();
    })();
  });
};

// 从API加载知识图谱数据
const loadFromApi = async () => {
  if (!props.courseId) {
    return;
  }

  loading.value = true;
  graphError.value = "";
  try {
    const res = await http.get("/api/knowledge-graph/data", {
      params: { courseId: props.courseId },
    });
    if (res.data?.data) {
      if (res.data.data.mock) {
        console.warn("[KnowledgeGraph] Backend returned mock graph data");
        graphError.value = t("knowledgeGraph.messages.mock");
        applyGraphData({ nodes: [], links: [] });
      } else {
        applyGraphData(res.data.data);
      }
      renderGraph();
    }
  } catch (error) {
    console.error("[KnowledgeGraph] Load failed:", error);
    graphError.value = t("knowledgeGraph.messages.loadFailed");
    applyGraphData({ nodes: [], links: [] });
    ElMessage.error(t("knowledgeGraph.messages.toastFailed"));
    renderGraph();
  } finally {
    loading.value = false;
  }
};

// 加载关联实体
const loadRelatedEntities = async (entityId) => {
  try {
    const res = await http.get("/api/knowledge-graph/related", {
      params: { entityId },
    });
    return res.data?.data || [];
  } catch (error) {
    console.error("[KnowledgeGraph] Load related failed:", error);
    return [];
  }
};

// 初始化图谱
const initGraph = async () => {
  if (!svgRef.value || !graphContainer.value) return;
  const d3 = await ensureD3();

  const container = graphContainer.value;
  const width = container.clientWidth || 600;
  const height = container.clientHeight || 400;

  // 清除旧内容
  d3.select(svgRef.value).selectAll("*").remove();

  svg = d3.select(svgRef.value).attr("width", width).attr("height", height);

  // 缩放行为
  zoomBehavior = d3
    .zoom()
    .scaleExtent([0.3, 3])
    .on("zoom", (event) => {
      g.attr("transform", event.transform);
    });

  svg.call(zoomBehavior);

  // 主容器
  g = svg.append("g");

  // 箭头定义
  svg
    .append("defs")
    .selectAll("marker")
    .data(["arrow"])
    .join("marker")
    .attr("id", (d) => d)
    .attr("viewBox", "0 -5 10 10")
    .attr("refX", 25)
    .attr("refY", 0)
    .attr("markerWidth", 6)
    .attr("markerHeight", 6)
    .attr("orient", "auto")
    .append("path")
    .attr("fill", "#999")
    .attr("d", "M0,-5L10,0L0,5");

  // 力导向布局
  simulation = d3
    .forceSimulation(nodes.value)
    .force(
      "link",
      d3
        .forceLink(links.value)
        .id((d) => d.id)
        .distance(100),
    )
    .force("charge", d3.forceManyBody().strength(-300))
    .force("center", d3.forceCenter(width / 2, height / 2))
    .force("collision", d3.forceCollide().radius(40));

  updateGraph();
};

// 更新图谱
const updateGraph = async () => {
  if (!g || !simulation) return;
  const d3 = await ensureD3();

  // 连线
  const link = g
    .selectAll(".link")
    .data(links.value)
    .join("line")
    .attr("class", "link")
    .attr("stroke", resolveThemeColor("--color-border", "#E2E8F0"))
    .attr("stroke-opacity", 0.6)
    .attr("stroke-width", 2)
    .attr("marker-end", "url(#arrow)");

  // 连线标签
  const linkLabel = g
    .selectAll(".link-label")
    .data(links.value)
    .join("text")
    .attr("class", "link-label")
    .attr("font-size", 12)
    .attr("fill", resolveThemeColor("--text-secondary", "#64748B"))
    .attr("text-anchor", "middle")
    .text((d) => d.label || d.type || "");

  // 节点容器
  const node = g
    .selectAll(".node")
    .data(nodes.value)
    .join("g")
    .attr("class", "node")
    .call(
      d3
        .drag()
        .on("start", dragstarted)
        .on("drag", dragged)
        .on("end", dragended),
    );

  // 节点圆形
  node
    .selectAll("circle")
    .data((d) => [d])
    .join("circle")
    .attr("r", (d) => getNodeRadius(d))
    .attr("fill", (d) => getNodeFill(d.type))
    .attr("stroke", resolveThemeColor("--color-surface", "#FFFFFF"))
    .attr("stroke-width", 2)
    .style("cursor", "pointer")
    .on("click", async (event, d) => {
      event.stopPropagation();
      // 加载关联实体
      const relations = await loadRelatedEntities(d.id);
      d.relations = relations;
      handleNodeClick(d);
    });

  // 节点标签
  node
    .selectAll("text")
    .data((d) => [d])
    .join("text")
    .attr("dy", (d) => getNodeRadius(d) + 16)
    .attr("text-anchor", "middle")
    .attr("font-size", 12)
    .attr("fill", "var(--text-primary)")
    .attr("opacity", showLabels.value ? 1 : 0)
    .text((d) => truncate(d.name, 8));

  // 力导向模拟
  simulation.nodes(nodes.value);
  simulation.force("link").links(links.value);
  simulation.alpha(1).restart();

  simulation.on("tick", () => {
    link
      .attr("x1", (d) => d.source.x)
      .attr("y1", (d) => d.source.y)
      .attr("x2", (d) => d.target.x)
      .attr("y2", (d) => d.target.y);

    linkLabel
      .attr("x", (d) => (d.source.x + d.target.x) / 2)
      .attr("y", (d) => (d.source.y + d.target.y) / 2);

    node.attr("transform", (d) => `translate(${d.x},${d.y})`);
  });
};

// 拖拽事件
function dragstarted(event, d) {
  if (!event.active) simulation.alphaTarget(0.3).restart();
  d.fx = d.x;
  d.fy = d.y;
}

function dragged(event, d) {
  d.fx = event.x;
  d.fy = event.y;
}

function dragended(event, d) {
  if (!event.active) simulation.alphaTarget(0);
  d.fx = null;
  d.fy = null;
}

const deriveOneHopRelations = (nodeId) => {
  if (!nodeId) return [];
  const idStr = String(nodeId);
  const byId = new Map(
    (nodes.value || []).map((n) => [String(n?.id), n]),
  );
  const seen = new Set();
  const related = [];
  for (const link of links.value || []) {
    const src = String(link?.source?.id ?? link?.source ?? "");
    const tgt = String(link?.target?.id ?? link?.target ?? "");
    const neighborId = src === idStr ? tgt : tgt === idStr ? src : "";
    if (!neighborId || neighborId === idStr || seen.has(neighborId)) continue;
    const neighbor = byId.get(neighborId);
    if (!neighbor) continue;
    seen.add(neighborId);
    related.push({
      id: neighbor.id,
      name: neighbor.name,
      type: neighbor.type,
      relation: link?.label || link?.type || "",
    });
  }
  return related;
};

const selectedRelations = computed(() => {
  if (!selectedNode.value) return [];
  const explicit = selectedNode.value.relations;
  if (Array.isArray(explicit) && explicit.length) {
    return explicit;
  }
  return deriveOneHopRelations(selectedNode.value.id);
});

const closeDetail = () => {
  detailVisible.value = false;
  selectedNode.value = null;
  if (activeType.value === "ALL") {
    applyNeighborhoodHighlight(null);
  } else {
    setTypeFilter(activeType.value);
  }
};

// 节点点击
const handleNodeClick = (node) => {
  selectedNode.value = node;
  detailVisible.value = true;
  applyNeighborhoodHighlight(node?.id);
  emit("node-click", node);
};

// 缩放控制
const applyZoomScale = (scaleFactor) => {
  if (!svg || !zoomBehavior) return;
  if (prefersReducedMotion()) {
    svg.call(zoomBehavior.scaleBy, scaleFactor);
    return;
  }
  svg.transition().call(zoomBehavior.scaleBy, scaleFactor);
};

const applyZoomTransform = (transform, duration = 600) => {
  if (!svg || !zoomBehavior) return;
  if (prefersReducedMotion()) {
    svg.call(zoomBehavior.transform, transform);
    return;
  }
  svg.transition().duration(duration).call(zoomBehavior.transform, transform);
};

const zoomIn = () => {
  applyZoomScale(1.3);
};

const zoomOut = () => {
  applyZoomScale(0.7);
};

const resetZoom = async () => {
  if (!svg || !zoomBehavior) return;
  activeType.value = "ALL";
  applyNeighborhoodHighlight(null);
  const d3 = await ensureD3();
  applyZoomTransform(d3.zoomIdentity, 250);
};

// 聚焦节点（供外部搜索结果调用）
const focusNode = async (nodeId) => {
  if (!nodeId) return false;
  const d3 = await ensureD3();
  const idStr = String(nodeId);
  const target = nodes.value.find((n) => n && String(n.id) === idStr);
  if (!target) return false;

  // 尽量补齐关联关系并打开详情
  try {
    const relations = await loadRelatedEntities(target.id);
    target.relations = relations;
  } catch {
    // ignore
  }
  handleNodeClick(target);

  if (!svg || !zoomBehavior || !graphContainer.value) return true;
  if (target.x === undefined || target.y === undefined) return true;

  const width = graphContainer.value.clientWidth || 600;
  const height = graphContainer.value.clientHeight || 400;
  const scale = 1.6;
  const x = width / 2 - target.x * scale;
  const y = height / 2 - target.y * scale;
  applyZoomTransform(d3.zoomIdentity.translate(x, y).scale(scale), 250);

  return true;
};

defineExpose({ focusNode });

// 工具函数
const getNodeRadius = (node) => {
  const base = 16;
  if (node.importance) return base + node.importance * 4;
  return base;
};

const truncate = (str, len) => {
  if (!str) return "";
  return str.length > len ? str.slice(0, len) + "..." : str;
};

const getNodeTypeLabel = (type) => {
  const normalized = normalizeNodeType(type);
  const labels = {
    concept: t("knowledgeGraph.types.concept"),
    theorem: t("knowledgeGraph.types.theorem"),
    formula: t("knowledgeGraph.types.formula"),
    example: t("knowledgeGraph.types.example"),
    definition: t("knowledgeGraph.types.definition"),
    skill: t("knowledgeGraph.types.skill"),
    topic: t("knowledgeGraph.types.topic"),
  };
  return labels[normalized] || type || t("knowledgeGraph.types.unknown");
};

// 监听标签显示
watch(showLabels, () => {
  if (g) {
    g.selectAll(".node text")
      .transition()
      .duration(prefersReducedMotion() ? 0 : 200)
      .attr("opacity", showLabels.value ? 1 : 0);
  }
});

// 监听courseId变化
watch(
  () => props.courseId,
  (newId) => {
    if (newId) {
      void loadFromApi();
      return;
    }
    if (props.data?.nodes?.length) {
      const usesMockData = props.data?.mock === true;
      graphError.value = usesMockData ? t("knowledgeGraph.messages.mock") : "";
      applyGraphData(usesMockData ? { nodes: [], links: [] } : props.data);
    } else {
      graphError.value = "";
      applyGraphData({ nodes: [], links: [] });
    }
    renderGraph();
  },
  { immediate: false },
);

// 监听数据变化
watch(
  () => props.data,
  (newData) => {
    if (props.courseId) {
      return;
    }
    const usesMockData = newData?.mock === true;
    graphError.value = usesMockData ? t("knowledgeGraph.messages.mock") : "";
    applyGraphData(usesMockData ? { nodes: [], links: [] } : newData);
    renderGraph();
  },
  { deep: true },
);

onMounted(() => {
  if (props.courseId) {
    void loadFromApi();
  } else if (props.data?.nodes?.length) {
    const usesMockData = props.data?.mock === true;
    graphError.value = usesMockData ? t("knowledgeGraph.messages.mock") : "";
    applyGraphData(usesMockData ? { nodes: [], links: [] } : props.data);
    renderGraph();
  } else {
    graphError.value = "";
    applyGraphData({ nodes: [], links: [] });
  }

  // 响应式调整
  resizeObserver = new window.ResizeObserver(() => {
    if (graphContainer.value && svgRef.value && d3Lib) {
      const width = graphContainer.value.clientWidth;
      const height = graphContainer.value.clientHeight;
      d3Lib.select(svgRef.value).attr("width", width).attr("height", height);
      if (simulation) {
        simulation.force("center", d3Lib.forceCenter(width / 2, height / 2));
        simulation.alpha(0.3).restart();
      }
    }
  });
  if (graphContainer.value) {
    resizeObserver.observe(graphContainer.value);
  }
});

onUnmounted(() => {
  if (resizeObserver) {
    resizeObserver.disconnect();
    resizeObserver = null;
  }
  clearGraph();
});
</script>

<style scoped>
.knowledge-graph {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 400px;
}

.graph-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  background: var(--surface-1);
  border-bottom: 1px solid var(--border-subtle);
}

.graph-header h3 {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.graph-controls {
  display: flex;
  align-items: center;
  gap: 12px;
}

.graph-zoom-group {
  display: inline-flex;
  align-items: center;
  height: 36px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-2);
  overflow: hidden;
}

.graph-tool-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  transition: background-color 0.16s ease, color 0.16s ease;
}

.graph-tool-btn + .graph-tool-btn {
  border-left: 1px solid var(--border-subtle);
}

.graph-tool-btn:hover {
  background: var(--surface-1);
  color: var(--text-primary);
}

.graph-tool-btn:focus-visible,
.graph-label-toggle:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: -2px;
}

.graph-label-toggle {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  padding: 0 12px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 500;
  line-height: 1;
  cursor: pointer;
  white-space: nowrap;
  transition:
    background-color 0.16s ease,
    border-color 0.16s ease,
    color 0.16s ease;
}

.graph-label-toggle:hover {
  background: var(--surface-1);
  color: var(--text-primary);
}

.graph-label-toggle.is-active {
  border-color: rgba(var(--color-primary-rgb), 0.32);
  background: var(--color-primary-soft);
  color: var(--color-primary);
}

.graph-switch-track {
  position: relative;
  width: 28px;
  height: 16px;
  border-radius: 999px;
  background: var(--border-strong, #cbd5e1);
  flex-shrink: 0;
  transition: background-color 0.16s ease;
}

.graph-label-toggle.is-active .graph-switch-track {
  background: var(--color-primary);
}

.graph-switch-thumb {
  position: absolute;
  top: 2px;
  left: 2px;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: var(--surface-1);
  transition: transform 0.16s ease;
}

.graph-label-toggle.is-active .graph-switch-thumb {
  transform: translateX(12px);
}

.graph-workspace {
  display: flex;
  flex: 1;
  min-height: 0;
  gap: 12px;
  padding: 12px;
}

.graph-container {
  flex: 1;
  min-width: 0;
  position: relative;
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  overflow: hidden;
}

.graph-detail-panel {
  width: 300px;
  flex-shrink: 0;
  background: var(--surface-1);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 16px;
  overflow-y: auto;
}

.graph-detail-panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--border-subtle);
}

.graph-detail-panel__title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  line-height: 1.4;
  color: var(--text-primary);
  min-width: 0;
  word-break: break-word;
}

.graph-detail-panel__close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  padding: 0;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
  color: var(--text-secondary);
  cursor: pointer;
  flex-shrink: 0;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.graph-detail-panel__close:hover {
  background: var(--el-fill-color-light);
  color: var(--text-primary);
}

.graph-filter-bar {
  position: absolute;
  top: 12px;
  left: 12px;
  z-index: 2;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.graph-filter-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-height: 28px;
  padding: 0 12px;
  border-radius: 999px;
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  color: var(--text-secondary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.graph-filter-chip.is-active {
  border-color: rgba(var(--color-primary-rgb), 0.36);
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
}

.graph-filter-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.graph-container.loading {
  pointer-events: none;
}

.graph-svg {
  width: 100%;
  height: 100%;
  display: block;
}

.graph-loading,
.graph-empty {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  color: var(--el-text-color-secondary);
}

.graph-loading .el-icon {
  font-size: 32px;
}

.node-detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.detail-meta-row .label {
  font-size: 12px;
  font-weight: 500;
  color: var(--text-secondary);
}

.detail-type-badge {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 28px;
  padding: 0 12px;
  border-radius: 999px;
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
  color: var(--text-primary);
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
}

.detail-type-badge__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.detail-item {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.detail-item .label {
  display: block;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-secondary);
}

.detail-item p {
  margin: 0;
  font-size: 14px;
  line-height: 1.6;
  color: var(--text-primary);
}

.jump-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.jump-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.jump-action-btn {
  width: 100%;
}

.jump-action-ai {
  grid-column: 1 / -1;
  width: 100%;
}

.jump-muted {
  font-size: 12px;
  color: var(--text-secondary);
}

.relation-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.relation-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 8px 12px;
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  color: var(--text-primary);
  font-size: 13px;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease;
}

.relation-item:hover {
  border-color: var(--border-default);
  background: var(--surface-1);
}

.relation-item__main {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.relation-item__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 深色模式 */
[data-theme="dark"] .graph-container,
html.dark .graph-container {
  background: var(--surface-2);
  border-color: var(--border-default);
}

[data-theme="dark"] .graph-detail-panel,
html.dark .graph-detail-panel {
  background: var(--surface-1);
  border-color: var(--border-default);
}

[data-theme="dark"] .graph-zoom-group,
html.dark .graph-zoom-group,
[data-theme="dark"] .graph-label-toggle,
html.dark .graph-label-toggle {
  background: var(--surface-2);
  border-color: var(--border-default);
}

[data-theme="dark"] .graph-label-toggle.is-active,
html.dark .graph-label-toggle.is-active {
  background: var(--color-primary-soft);
  border-color: rgba(var(--color-primary-rgb), 0.45);
  color: var(--color-primary);
}

[data-theme="dark"] .detail-type-badge,
html.dark .detail-type-badge {
  background: var(--surface-2);
  border-color: var(--border-default);
  color: var(--text-primary);
}

@media (max-width: 900px) {
  .graph-workspace {
    flex-direction: column;
  }

  .graph-detail-panel {
    width: 100%;
    max-height: 280px;
  }
}

/* D3样式 */
:deep(.link) {
  stroke: var(--el-border-color);
}

:deep(.node circle) {
  filter: drop-shadow(0 2px 4px rgba(0, 0, 0, 0.1));
  transition:
    transform 0.2s,
    filter 0.2s,
    stroke 0.2s,
    stroke-width 0.2s;
}

:deep(.node circle:hover) {
  transform: scale(1.1);
  filter: drop-shadow(0 6px 12px rgba(37, 99, 235, 0.18));
}

:deep(.node circle:focus-visible) {
  stroke: var(--el-color-primary);
  stroke-width: 3;
  filter: drop-shadow(0 0 0 rgba(37, 99, 235, 0.35));
}

:deep(.link-label) {
  pointer-events: none;
}

@media (prefers-reduced-motion: reduce) {
  .graph-tool-btn,
  .graph-label-toggle,
  .graph-switch-track,
  .graph-switch-thumb {
    transition: none;
  }

  :deep(.node circle) {
    transition-property: filter, stroke, stroke-width;
    transition-duration: 0.12s;
  }

  :deep(.node circle:hover) {
    transform: none;
    filter: drop-shadow(0 0 0 rgba(37, 99, 235, 0.2));
  }

  :deep(.node circle:focus-visible) {
    transform: none;
  }
}
</style>
