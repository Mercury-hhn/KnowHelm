import { ref, onMounted, onUnmounted, watch, nextTick, computed } from "vue";
import { useI18n } from "vue-i18n";
import { onBeforeRouteLeave } from "vue-router";
import { useAuthStore } from "@/store/auth";
import { confirmAction } from "@/utils/notify";
import http from "@/api/http";
import { ElMessage } from "element-plus";
import {
  buildKnowledgeGraphSavePayload,
  canPreviewKnowledgeGraphExtraction,
  canSaveKnowledgeGraphExtraction,
  normalizeKnowledgeGraphExtractionResult,
} from "@/utils/knowledgeGraph";

export const TEACHKNOWLEDGEGRAPHPAGE_CONTEXT_KEY = Symbol("TeachKnowledgeGraphPageContext");

export function useTeachKnowledgeGraph() {
const { t } = useI18n();

const auth = useAuthStore();

let disposed = false,
  accountEpoch = 0,
  scopeEpoch = 0,
  graphEpoch = 0,
  searchEpoch = 0,
  extractEpoch = 0,
  qaEpoch = 0,
  coursesEpoch = 0,
  renderEpoch = 0;

let extractController = null,
  qaController = null;

const authorized = () =>
  Boolean(
    auth.token &&
      auth.profile?.id &&
      ["TEACHER", "ADMIN"].includes(auth.profile.role),
  );

const snapshot = () => ({
  account: accountEpoch,
  scope: scopeEpoch,
  course: selectedCourseId.value,
});

const current = (request) =>
  !disposed &&
  authorized() &&
  request.account === accountEpoch &&
  request.scope === scopeEpoch &&
  String(request.course) === String(selectedCourseId.value);

const coursesLoading = ref(false),
  coursesError = ref(false),
  graphError = ref(false),
  searchError = ref(false),
  searchDone = ref(false),
  bindError = ref(false),
  extractError = ref(""),
  saveError = ref(""),
  saveUnknown = ref(false);

const loading = ref(false);

const selectedCourseId = ref(null);

const courseList = ref([]);

const graphData = ref({ nodes: [], links: [] });

const searchQuery = ref("");

const qaInput = ref("");

const qaAsking = ref(false);

const qaHistory = ref([]);

const qaHistoryRef = ref(null);

const searchResults = ref([]);

const graphContainer = ref(null);

const graphSvg = ref(null);

const selectedNode = ref(null);

const showExtractDialog = ref(false);

const extractContent = ref("");

const extracting = ref(false);

const extractedEntities = ref([]);

const extractedRelations = ref([]);

const extractedMeta = ref({ mock: false, message: "", extractionToken: "" });

const bindOptionsLoading = ref(false);

const sectionOptions = ref([]);

const resourceOptions = ref([]);

const bindSectionId = ref(null);

const bindResourceId = ref(null);

const filteredResourceOptions = computed(() => {
  const sectionId = Number(bindSectionId.value);
  if (!Number.isFinite(sectionId) || sectionId <= 0) {
    return resourceOptions.value;
  }
  return (resourceOptions.value || []).filter(
    (item) => Number(item?.sectionId) === sectionId,
  );
});

const resolveNodeId = (value) => {
  if (value && typeof value === "object") return value.id;
  return value;
};

const selectedNodeRelations = computed(() => {
  if (!selectedNode.value) return [];
  const currentId = String(selectedNode.value.id);
  return (graphData.value.links || [])
    .filter((link) => {
      const sourceId = String(resolveNodeId(link.source));
      const targetId = String(resolveNodeId(link.target));
      return sourceId === currentId || targetId === currentId;
    })
    .map((link) => {
      const sourceId = String(resolveNodeId(link.source));
      const otherId =
        sourceId === currentId ? String(resolveNodeId(link.target)) : sourceId;
      const other = graphData.value.nodes.find(
        (node) => String(node.id) === otherId,
      );
      return {
        label: link.label || link.type || link.relationType || "",
        name: other?.name || otherId,
      };
    });
});

const graphNodeRows = computed(() =>
  [...(graphData.value.nodes || [])]
    .map((node) => {
      const rawType = String(node.type || "").toLowerCase();
      const typeLabel =
        rawType === "concept"
          ? t("teach.knowledgeGraphPage.legend.concept")
          : rawType === "skill"
            ? t("teach.knowledgeGraphPage.legend.skill")
            : rawType === "topic"
              ? t("teach.knowledgeGraphPage.legend.topic")
              : node.type || t("teach.knowledgeGraphPage.detail.unknownType");

      return {
        ...node,
        typeLabel,
      };
    })
    .sort((a, b) => {
      const typeDiff = String(a.type || "").localeCompare(String(b.type || ""));
      if (typeDiff) return typeDiff;
      return String(a.name || "").localeCompare(String(b.name || ""));
    }),
);

const getResourceLabel = (resource) => {
  if (!resource) return t("teach.knowledgeGraphPage.resource.untitled");
  const fileName = resource.fileName || resource.title || resource.name;
  if (fileName) {
    return fileName;
  }
  const type = resource.type ? `(${resource.type})` : "";
  return `${type}${resource.url || t("teach.knowledgeGraphPage.resource.fallback")}`;
};

const normalizeListPayload = (payload) => {
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload?.records)) return payload.records;
  if (Array.isArray(payload?.data?.records)) return payload.data.records;
  throw new Error("Invalid list");
};

const loadBindOptions = async () => {
  if (!authorized() || !selectedCourseId.value) {
    sectionOptions.value = [];
    resourceOptions.value = [];
    return;
  }

  bindOptionsLoading.value = true;
  bindError.value = false;
  const scope = snapshot();
  try {
    const [sectionRes, resourceRes] = await Promise.allSettled([
      http.get("/api/sections", {
        params: { courseId: scope.course, page: 1, size: 100 },
        timeout: 10000,
      }),
      http.get("/api/resources", {
        params: { courseId: scope.course, page: 1, size: 100 },
        timeout: 10000,
      }),
    ]);
    if (!current(scope)) return;

    if (sectionRes.status === "fulfilled") {
      sectionOptions.value = normalizeListPayload(sectionRes.value?.data?.data);
    } else {
      sectionOptions.value = [];
      bindError.value = true;
    }

    if (resourceRes.status === "fulfilled") {
      resourceOptions.value = normalizeListPayload(
        resourceRes.value?.data?.data,
      );
    } else {
      resourceOptions.value = [];
      bindError.value = true;
    }
  } catch {
    if (!current(scope)) return;
    bindError.value = true;
    sectionOptions.value = [];
    resourceOptions.value = [];
  } finally {
    if (current(scope)) bindOptionsLoading.value = false;
  }
};

const resetExtractedState = () => {
  extractedEntities.value = [];
  extractedRelations.value = [];
  extractedMeta.value = { mock: false, message: "", extractionToken: "" };
};

const resetExtractDialogState = () => {
  extractContent.value = "";
  bindSectionId.value = null;
  bindResourceId.value = null;
  resetExtractedState();
};

const showPreviewDialog = ref(false);

const saving = ref(false);

const getTypeTagType = (type) => {
  const types = {
    CONCEPT: "primary",
    SKILL: "success",
    TOPIC: "warning",
  };
  return types[type] || "info";
};

const loadCourses = async () => {
  if (!authorized()) return;
  const account = accountEpoch,
    version = ++coursesEpoch;
  coursesLoading.value = true;
  coursesError.value = false;
  try {
    const { data } = await http.get("/api/courses/teaching", {
      silentHttpError: true,
    });
    if (
      disposed ||
      account !== accountEpoch ||
      version !== coursesEpoch ||
      !authorized()
    )
      return;
    courseList.value = normalizeListPayload(data?.data);
  } catch {
    if (
      !disposed &&
      account === accountEpoch &&
      version === coursesEpoch &&
      authorized()
    ) {
      courseList.value = [];
      coursesError.value = true;
    }
  } finally {
    if (!disposed && account === accountEpoch && version === coursesEpoch)
      coursesLoading.value = false;
  }
};

const loadGraphData = async () => {
  if (!selectedCourseId.value) {
    cancelFocusMotion();
    graphData.value = { nodes: [], links: [] };
    selectedNode.value = null;
    return;
  }
  if (!authorized()) return;
  const scope = snapshot(),
    version = ++graphEpoch;
  loading.value = true;
  graphError.value = false;
  cleanupGraphMotion();
  graphData.value = { nodes: [], links: [] };
  selectedNode.value = null;
  try {
    const { data } = await http.get("/api/knowledge-graph/data", {
      params: { courseId: scope.course },
      silentHttpError: true,
    });
    if (!current(scope) || version !== graphEpoch) return;
    if (!Array.isArray(data?.data?.nodes) || !Array.isArray(data?.data?.links))
      throw new Error("Invalid graph");
    const ids = new Set(data.data.nodes.map((node) => String(node?.id)));
    if (
      ids.size !== data.data.nodes.length ||
      data.data.nodes.some(
        (node) => node?.id == null || typeof node.name !== "string",
      ) ||
      data.data.links.some(
        (link) =>
          !ids.has(String(resolveNodeId(link?.source))) ||
          !ids.has(String(resolveNodeId(link?.target))),
      )
    )
      throw new Error("Invalid graph references");
    graphData.value = data.data;
    const currentId = selectedNode.value?.id;
    selectedNode.value = currentId
      ? (graphData.value.nodes || []).find(
          (node) => String(node.id) === String(currentId),
        ) || null
      : null;
    if (!selectedNode.value) {
      cancelFocusMotion();
    }
  } catch {
    if (!current(scope) || version !== graphEpoch) return;
    graphError.value = true;
    cancelFocusMotion();
    graphData.value = { nodes: [], links: [] };
    selectedNode.value = null;
  } finally {
    if (current(scope) && version === graphEpoch) {
      loading.value = false;
      await nextTick();
      if (current(scope) && !graphError.value)
        void renderGraph().catch(() => {
          if (current(scope) && version === graphEpoch) {
            graphError.value = true;
            cleanupGraphMotion();
          }
        });
    }
  }
};

const handleSearch = async () => {
  const scope = snapshot(),
    version = ++searchEpoch,
    query = searchQuery.value.trim();
  searchResults.value = [];
  searchError.value = searchDone.value = false;
  if (!authorized() || loading.value || graphError.value) return;
  if (!searchQuery.value.trim() || !selectedCourseId.value) {
    searchResults.value = [];
    return;
  }

  try {
    const { data } = await http.get("/api/knowledge-graph/search", {
      params: {
        courseId: scope.course,
        query,
        limit: 10,
      },
    });
    if (
      !current(scope) ||
      version !== searchEpoch ||
      query !== searchQuery.value.trim()
    )
      return;
    searchResults.value = normalizeListPayload(data?.data);
    searchDone.value = true;
  } catch {
    if (
      current(scope) &&
      version === searchEpoch &&
      query === searchQuery.value.trim()
    )
      searchError.value = true;
  }
};

const handleExtract = async () => {
  if (
    !authorized() ||
    !selectedCourseId.value ||
    extracting.value ||
    saving.value ||
    saveUnknown.value ||
    bindOptionsLoading.value ||
    bindError.value
  )
    return;
  if (!extractContent.value.trim()) {
    ElMessage.warning(t("teach.knowledgeGraphPage.messages.contentRequired"));
    return;
  }

  extracting.value = true;
  extractError.value = "";
  const scope = snapshot(),
    version = ++extractEpoch;
  extractController = new globalThis.AbortController();
  const controller = extractController;
  try {
    const { data } = await http.post(
      "/api/knowledge-graph/extract",
      {
        courseId: scope.course,
        content: extractContent.value,
      },
      { signal: controller.signal, silentHttpError: true },
    );
    if (!current(scope) || version !== extractEpoch) return;
    const result = normalizeKnowledgeGraphExtractionResult(data.data || {});
    extractedMeta.value = {
      mock: data?.data?.mock !== false,
      message: result.message,
      extractionToken: result.extractionToken,
    };
    extractedEntities.value = result.entities;
    extractedRelations.value = result.relations;
    if (!result.entities.length) {
      ElMessage.warning(t("teach.knowledgeGraphPage.messages.extractEmpty"));
      return;
    }
    if (
      data?.data?.mock !== false ||
      !canPreviewKnowledgeGraphExtraction(result)
    ) {
      ElMessage.warning(
        result.message || t("teach.knowledgeGraphPage.messages.extractBlocked"),
      );
      return;
    }
    showExtractDialog.value = false;
    showPreviewDialog.value = true;
    ElMessage.success(
      t("teach.knowledgeGraphPage.messages.extractSuccess", {
        count: extractedEntities.value.length,
      }),
    );
  } catch {
    if (!current(scope) || version !== extractEpoch) return;
    extractError.value = t("teach.knowledgeGraphPage.messages.extractFailed");
    ElMessage.error(t("teach.knowledgeGraphPage.messages.extractFailed"));
  } finally {
    if (current(scope) && version === extractEpoch) extracting.value = false;
  }
};

const stopExtract = () => {
  ++extractEpoch;
  extractController?.abort();
  extractController = null;
  extracting.value = false;
};

const removeEntity = (idx) => {
  if (saving.value || saveUnknown.value) return;
  const [removedEntity] = extractedEntities.value.splice(idx, 1);
  const removedName = removedEntity?.name;
  if (!removedName) {
    return;
  }
  extractedRelations.value = extractedRelations.value.filter(
    (relation) =>
      relation?.source !== removedName && relation?.target !== removedName,
  );
};

const handleSave = async () => {
  if (
    !authorized() ||
    !selectedCourseId.value ||
    saving.value ||
    saveUnknown.value
  )
    return;
  if (extractedMeta.value.mock) {
    ElMessage.warning(
      extractedMeta.value.message ||
        t("teach.knowledgeGraphPage.messages.saveBlocked"),
    );
    return;
  }
  if (
    !canSaveKnowledgeGraphExtraction({
      ...extractedMeta.value,
      entities: extractedEntities.value,
      relations: extractedRelations.value,
    })
  ) {
    ElMessage.warning(
      extractedMeta.value.message ||
        t("teach.knowledgeGraphPage.messages.saveBlocked"),
    );
    return;
  }
  if (!extractedEntities.value.length) {
    ElMessage.warning(t("teach.knowledgeGraphPage.messages.noEntities"));
    return;
  }

  saving.value = true;
  saveError.value = "";
  const scope = snapshot();
  try {
    const { data } = await http.post(
      "/api/knowledge-graph/save",
      buildKnowledgeGraphSavePayload({
        courseId: scope.course,
        entities: extractedEntities.value,
        relations: extractedRelations.value,
        mock: extractedMeta.value.mock,
        extractionToken: extractedMeta.value.extractionToken,
        sectionId: bindSectionId.value || null,
        resourceId: bindResourceId.value || null,
      }),
    );
    if (!current(scope)) return;
    const result = data?.data || {};
    const entityCount = result.entityCount;
    const relationCount = result.relationCount;
    const error = result?.error;
    if (
      !Number.isSafeInteger(entityCount) ||
      entityCount < 0 ||
      !Number.isSafeInteger(relationCount) ||
      relationCount < 0
    )
      throw new Error("Unconfirmed save");
    if (error) {
      saveError.value = String(error);
      if (entityCount > 0 || relationCount > 0) {
        saveUnknown.value = true;
        ElMessage.warning(
          t("teach.knowledgeGraphPage.messages.partialSave", {
            entityCount,
            relationCount,
            error,
          }),
        );
      } else {
        ElMessage.error(error);
      }
      return;
    } else {
      if (
        entityCount !== extractedEntities.value.length ||
        relationCount !== extractedRelations.value.length
      )
        throw new Error("Unconfirmed counts");
      ElMessage.success(
        t("teach.knowledgeGraphPage.messages.saveSuccess", {
          entityCount,
          relationCount,
        }),
      );
    }
    showPreviewDialog.value = false;
    resetExtractDialogState();
    loadGraphData();
  } catch (e) {
    if (!current(scope)) return;
    const status = Number(e?.response?.status),
      code = Number(e?.response?.data?.code);
    saveUnknown.value =
      status >= 500 ||
      code >= 500 ||
      !((status >= 400 && status < 500) || (code >= 400 && code < 500));
    saveError.value = t(
      saveUnknown.value
        ? "teach.knowledgeGraphPage.contract.unknownSave"
        : "teach.knowledgeGraphPage.messages.saveFailed",
    );
    ElMessage.error(t("teach.knowledgeGraphPage.messages.saveFailed"));
  } finally {
    if (current(scope)) saving.value = false;
  }
};

const closePreview = async (done) => {
  if (saving.value) return;
  const scope = snapshot(),
    preview = extractedEntities.value;
  if (
    (extractedEntities.value.length || saveUnknown.value) &&
    !(await confirmAction(t("teach.knowledgeGraphPage.contract.discard")))
  )
    return;
  if (!current(scope) || preview !== extractedEntities.value) return;
  showPreviewDialog.value = false;
  saveUnknown.value = false;
  saveError.value = "";
  resetExtractedState();
  if (typeof done === "function") done();
};

const hasDraft = () =>
  Boolean(
    extractContent.value.trim() ||
      extractedEntities.value.length ||
      saveUnknown.value,
  );

const changeCourse = async (value) => {
  if (
    !authorized() ||
    saving.value ||
    String(value) === String(selectedCourseId.value)
  )
    return;
  const scope = snapshot();
  if (
    hasDraft() &&
    !(await confirmAction(t("teach.knowledgeGraphPage.contract.discard")))
  )
    return;
  if (current(scope)) selectedCourseId.value = value;
};

let simulation = null;

let svgSelection = null;

let zoomBehavior = null;

let d3Lib = null;

let focusResetTimeoutId = null;

let focusMotionRunId = 0;

const REDUCED_MOTION_QUERY = "(prefers-reduced-motion: reduce)";

const prefersReducedMotion = () =>
  typeof window !== "undefined" &&
  window.matchMedia?.(REDUCED_MOTION_QUERY)?.matches === true;

const ensureD3 = async () => {
  if (!d3Lib) {
    d3Lib = await import("d3");
  }
  return d3Lib;
};

const clearFocusResetTimeout = () => {
  if (focusResetTimeoutId === null) return;
  window.clearTimeout(focusResetTimeoutId);
  focusResetTimeoutId = null;
};

const interruptGraphMotion = () => {
  if (!svgSelection) return;
  svgSelection.interrupt();
  svgSelection.selectAll("*").interrupt();
};

const resetFocusedNodeVisuals = ({ immediate = false } = {}) => {
  if (!svgSelection) return;

  const graphNodes = svgSelection.selectAll(".graph-node").interrupt();
  const graphLabels = svgSelection.selectAll(".graph-label").interrupt();

  if (immediate || prefersReducedMotion()) {
    graphNodes.attr("opacity", 1).attr("r", 20);
    graphLabels.attr("opacity", 1);
    return;
  }

  graphNodes.transition().duration(300).attr("opacity", 1).attr("r", 20);
  graphLabels.transition().duration(300).attr("opacity", 1);
};

const applyFocusedNodeVisuals = (node, { immediate = false } = {}) => {
  const graphNodes = svgSelection.selectAll(".graph-node").interrupt();
  const graphLabels = svgSelection.selectAll(".graph-label").interrupt();

  if (immediate || prefersReducedMotion()) {
    graphNodes
      .attr("opacity", (d) => (d.id === node.id ? 1 : 0.3))
      .attr("r", (d) => (d.id === node.id ? 28 : 18));
    graphLabels.attr("opacity", (d) => (d.id === node.id ? 1 : 0.3));
    return;
  }

  graphNodes
    .transition()
    .duration(300)
    .attr("opacity", (d) => (d.id === node.id ? 1 : 0.3))
    .attr("r", (d) => (d.id === node.id ? 28 : 18));

  graphLabels
    .transition()
    .duration(300)
    .attr("opacity", (d) => (d.id === node.id ? 1 : 0.3));
};

const cancelFocusMotion = ({ reset = false } = {}) => {
  focusMotionRunId += 1;
  clearFocusResetTimeout();
  interruptGraphMotion();
  if (reset) {
    resetFocusedNodeVisuals({ immediate: true });
  }
};

const cleanupGraphMotion = () => {
  ++renderEpoch;
  cancelFocusMotion();
  simulation?.stop();
  simulation = null;
  svgSelection?.selectAll("*").interrupt();
  svgSelection = null;
  zoomBehavior = null;
};

const focusNode = (nodeId) => {
  const node =
    graphData.value.nodes.find(
      (n) => n.id === nodeId || n.id?.toString() === nodeId?.toString(),
    ) || searchResults.value.find((n) => String(n.id) === String(nodeId));
  if (!node) return;
  cancelFocusMotion();
  const runId = focusMotionRunId;
  selectedNode.value = node;
  if (!svgSelection || !simulation) return;
  const immediate = prefersReducedMotion();

  // Highlight the node
  applyFocusedNodeVisuals(node, { immediate });

  // Zoom to node
  if (node.x !== undefined && node.y !== undefined) {
    const width = graphContainer.value?.clientWidth || 800;
    const height = 500;
    const scale = 1.5;
    const x = width / 2 - node.x * scale;
    const y = height / 2 - node.y * scale;

    void (async () => {
      const d3 = await ensureD3();
      if (runId !== focusMotionRunId || !svgSelection || !zoomBehavior) return;
      const transform = d3.zoomIdentity.translate(x, y).scale(scale);
      svgSelection.interrupt();
      if (immediate) {
        svgSelection.call(zoomBehavior.transform, transform);
        return;
      }
      svgSelection
        .transition()
        .duration(750)
        .call(zoomBehavior.transform, transform);
    })();
  }

  // Reset after 3 seconds
  if (immediate) {
    return;
  }

  focusResetTimeoutId = window.setTimeout(() => {
    if (runId !== focusMotionRunId) return;
    resetFocusedNodeVisuals();
    focusResetTimeoutId = null;
  }, 3000);
};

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

const renderGraph = async () => {
  if (!graphSvg.value || !graphData.value.nodes.length) return;
  const scope = snapshot(),
    version = ++renderEpoch;
  // Dynamically import D3.js
  const d3 = await ensureD3();
  if (
    !current(scope) ||
    version !== renderEpoch ||
    !graphSvg.value ||
    !graphData.value.nodes.length
  )
    return;

  // Clear previous
  cleanupGraphMotion();
  d3.select(graphSvg.value).selectAll("*").remove();

  const width = graphContainer.value?.clientWidth || 800;
  const height = 500;

  const svg = d3
    .select(graphSvg.value)
    .attr("width", width)
    .attr("height", height);

  svgSelection = svg;

  // Create container for zoom
  const container = svg.append("g").attr("class", "graph-container");

  // Setup zoom behavior
  zoomBehavior = d3
    .zoom()
    .scaleExtent([0.3, 3])
    .on("zoom", (event) => {
      container.attr("transform", event.transform);
    });

  svg.call(zoomBehavior);

  // Prepare data
  const nodes = graphData.value.nodes.map((n) => ({ ...n }));
  const links = (graphData.value.links || []).map((l) => ({
    source: typeof l.source === "object" ? l.source.id : l.source,
    target: typeof l.target === "object" ? l.target.id : l.target,
    label: l.label || l.type || "",
  }));

  // Create force simulation
  simulation = d3
    .forceSimulation(nodes)
    .force(
      "link",
      d3
        .forceLink(links)
        .id((d) => d.id)
        .distance(120),
    )
    .force("charge", d3.forceManyBody().strength(-300))
    .force("center", d3.forceCenter(width / 2, height / 2))
    .force("collision", d3.forceCollide().radius(40));

  // Draw links
  const link = container
    .append("g")
    .attr("class", "links")
    .selectAll("line")
    .data(links)
    .join("line")
    .attr("stroke", resolveThemeColor("--color-border", "#E2E8F0"))
    .attr("stroke-width", 2)
    .attr("stroke-opacity", 0.6);

  // Draw link labels
  const linkLabel = container
    .append("g")
    .attr("class", "link-labels")
    .selectAll("text")
    .data(links)
    .join("text")
    .attr("font-size", 10)
    .attr("fill", resolveThemeColor("--color-text-muted", "#94A3B8"))
    .attr("text-anchor", "middle")
    .text((d) => d.label);

  // Draw nodes
  const node = container
    .append("g")
    .attr("class", "nodes")
    .selectAll("circle")
    .data(nodes)
    .join("circle")
    .attr("r", 20)
    .attr("fill", (d) => getNodeColor(d.type))
    .attr("class", "graph-node")
    .attr("cursor", "pointer")
    .call(
      d3
        .drag()
        .on("start", (event, d) => {
          if (!event.active && !prefersReducedMotion())
            simulation.alphaTarget(0.3).restart();
          d.fx = d.x;
          d.fy = d.y;
        })
        .on("drag", (event, d) => {
          d.fx = event.x;
          d.fy = event.y;
          if (prefersReducedMotion()) {
            d.x = event.x;
            d.y = event.y;
            updatePositions();
          }
        })
        .on("end", (event, d) => {
          if (!event.active && !prefersReducedMotion())
            simulation.alphaTarget(0);
          d.fx = null;
          d.fy = null;
        }),
    );

  // Node hover effects
  node
    .on("mouseover", function () {
      const activeNode = d3.select(this).interrupt();
      if (prefersReducedMotion()) {
        activeNode
          .attr("r", 26)
          .attr("filter", "drop-shadow(0 4px 8px rgba(0,0,0,0.2))");
        return;
      }
      activeNode
        .transition()
        .duration(200)
        .attr("r", 26)
        .attr("filter", "drop-shadow(0 4px 8px rgba(0,0,0,0.2))");
    })
    .on("mouseout", function () {
      const activeNode = d3.select(this).interrupt();
      if (prefersReducedMotion()) {
        activeNode.attr("r", 20).attr("filter", null);
        return;
      }
      activeNode.transition().duration(200).attr("r", 20).attr("filter", null);
    })
    .on("click", (event, d) => {
      focusNode(d.id);
    });

  // Draw labels
  const label = container
    .append("g")
    .attr("class", "labels")
    .selectAll("text")
    .data(nodes)
    .join("text")
    .attr("class", "graph-label")
    .attr("text-anchor", "middle")
    .attr("dy", 35)
    .attr("font-size", 12)
    .attr("fill", resolveThemeColor("--color-text-secondary", "#475569"))
    .text((d) => (d.name || "").substring(0, 10));

  // Update positions on tick
  const updatePositions = () => {
    link
      .attr("x1", (d) => d.source.x)
      .attr("y1", (d) => d.source.y)
      .attr("x2", (d) => d.target.x)
      .attr("y2", (d) => d.target.y);

    linkLabel
      .attr("x", (d) => (d.source.x + d.target.x) / 2)
      .attr("y", (d) => (d.source.y + d.target.y) / 2);

    node.attr("cx", (d) => d.x).attr("cy", (d) => d.y);

    label.attr("x", (d) => d.x).attr("y", (d) => d.y);
  };
  simulation.on("tick", updatePositions);
  if (prefersReducedMotion()) {
    simulation.stop();
    simulation.tick(100);
    updatePositions();
  }
};

const getNodeColor = (type) => {
  const colors = {
    CONCEPT: resolveThemeColor("--color-primary", "#2563EB"),
    SKILL: resolveThemeColor("--color-success", "#10B981"),
    TOPIC: resolveThemeColor("--color-warning", "#F59E0B"),
  };
  return colors[type] || resolveThemeColor("--color-text-muted", "#94A3B8");
};

watch(
  selectedCourseId,
  () => {
    ++scopeEpoch;
    ++graphEpoch;
    ++searchEpoch;
    stopExtract();
    stopQa();
    cancelFocusMotion();
    cleanupGraphMotion();
    graphData.value = { nodes: [], links: [] };
    loading.value =
      graphError.value =
      searchError.value =
      searchDone.value =
        false;
    sectionOptions.value = resourceOptions.value = [];
    bindOptionsLoading.value = bindError.value = false;
    showExtractDialog.value = showPreviewDialog.value = false;
    qaHistory.value = [];
    qaInput.value = "";
    extractError.value = saveError.value = "";
    saveUnknown.value = false;
    searchQuery.value = "";
    searchResults.value = [];
    selectedNode.value = null;
    resetExtractDialogState();
    if (authorized() && selectedCourseId.value) void loadGraphData();
  },
  { flush: "sync" },
);

watch(bindSectionId, () => {
  const sectionId = Number(bindSectionId.value);
  if (!Number.isFinite(sectionId) || sectionId <= 0) {
    return;
  }
  const resourceId = Number(bindResourceId.value);
  if (!Number.isFinite(resourceId) || resourceId <= 0) {
    return;
  }
  const current = (resourceOptions.value || []).find(
    (item) => Number(item?.id) === resourceId,
  );
  if (current && Number(current?.sectionId) !== sectionId) {
    bindResourceId.value = null;
  }
});

watch(bindResourceId, () => {
  const resourceId = Number(bindResourceId.value);
  if (!Number.isFinite(resourceId) || resourceId <= 0) {
    return;
  }
  const current = (resourceOptions.value || []).find(
    (item) => Number(item?.id) === resourceId,
  );
  const sectionId = Number(current?.sectionId);
  if (Number.isFinite(sectionId) && sectionId > 0) {
    bindSectionId.value = sectionId;
  }
});

watch(showExtractDialog, (visible) => {
  if (!visible || !selectedCourseId.value) {
    return;
  }
  if (!sectionOptions.value.length && !resourceOptions.value.length) {
    void loadBindOptions();
  }
});

watch(showPreviewDialog, (visible) => {
  if (!visible) {
    resetExtractedState();
  }
});

const resetAccount = () => {
  ++accountEpoch;
  ++scopeEpoch;
  stopExtract();
  stopQa();
  cleanupGraphMotion();
  selectedCourseId.value = null;
  courseList.value = [];
  graphData.value = { nodes: [], links: [] };
  selectedNode.value = null;
  searchResults.value =
    qaHistory.value =
    sectionOptions.value =
    resourceOptions.value =
      [];
  searchQuery.value = qaInput.value = "";
  loading.value =
    saving.value =
    coursesLoading.value =
    bindOptionsLoading.value =
      false;
  coursesError.value =
    graphError.value =
    searchError.value =
    searchDone.value =
    bindError.value =
    saveUnknown.value =
      false;
  extractError.value = saveError.value = "";
  showExtractDialog.value = showPreviewDialog.value = false;
  resetExtractDialogState();
  if (authorized()) void loadCourses();
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => Boolean(auth.token),
  ],
  resetAccount,
  { flush: "sync" },
);

const protectUnload = (event) => {
  if (!saving.value && !hasDraft()) return;
  event.preventDefault();
  event.returnValue = "";
};

onBeforeRouteLeave(async () => {
  if (saving.value) return false;
  if (!hasDraft()) return true;
  const scope = snapshot();
  return (
    (await confirmAction(t("teach.knowledgeGraphPage.contract.discard"))) &&
    current(scope)
  );
});

onMounted(() => {
  resetAccount();
  window.addEventListener("beforeunload", protectUnload);
});

onUnmounted(() => {
  disposed = true;
  ++accountEpoch;
  stopExtract();
  stopQa();
  cleanupGraphMotion();
  window.removeEventListener("beforeunload", protectUnload);
});

const stopQa = () => {
  ++qaEpoch;
  qaController?.abort();
  qaController = null;
  qaAsking.value = false;
};

const askQuestion = async () => {
  const q = qaInput.value.trim();
  if (!authorized() || !q || !selectedCourseId.value || qaAsking.value) return;
  const scope = snapshot(),
    version = ++qaEpoch;
  qaController = new globalThis.AbortController();
  const controller = qaController;
  qaHistory.value.push({ role: "question", text: q });
  qaInput.value = "";
  qaAsking.value = true;
  await nextTick();
  if (!current(scope) || version !== qaEpoch) return;
  if (qaHistoryRef.value)
    qaHistoryRef.value.scrollTop = qaHistoryRef.value.scrollHeight;
  try {
    const { data } = await http.post(
      "/api/knowledge-graph/qa",
      {
        courseId: scope.course,
        question: q,
      },
      { signal: controller.signal, silentHttpError: true },
    );
    if (!current(scope) || version !== qaEpoch) return;
    const d = data?.data || {};
    if (typeof d.answer !== "string" || !d.answer.trim())
      throw new Error("Invalid answer");
    qaHistory.value.push({
      role: "answer",
      text: d.answer || t("teach.knowledgeGraphPage.qa.noAnswer"),
      entities: d.relatedEntities || [],
    });
  } catch {
    if (!current(scope) || version !== qaEpoch) return;
    qaHistory.value.push({
      role: "answer",
      text: t("teach.knowledgeGraphPage.qa.failed"),
      entities: [],
    });
  } finally {
    if (current(scope) && version === qaEpoch) {
      qaAsking.value = false;
      await nextTick();
      if (current(scope) && qaHistoryRef.value)
        qaHistoryRef.value.scrollTop = qaHistoryRef.value.scrollHeight;
    }
  }
};

  return {
    t,
    auth,
    disposed,
    accountEpoch,
    scopeEpoch,
    graphEpoch,
    searchEpoch,
    extractEpoch,
    qaEpoch,
    coursesEpoch,
    renderEpoch,
    extractController,
    qaController,
    authorized,
    snapshot,
    current,
    coursesLoading,
    coursesError,
    graphError,
    searchError,
    searchDone,
    bindError,
    extractError,
    saveError,
    saveUnknown,
    loading,
    selectedCourseId,
    courseList,
    graphData,
    searchQuery,
    qaInput,
    qaAsking,
    qaHistory,
    qaHistoryRef,
    searchResults,
    graphContainer,
    graphSvg,
    selectedNode,
    showExtractDialog,
    extractContent,
    extracting,
    extractedEntities,
    extractedRelations,
    extractedMeta,
    bindOptionsLoading,
    sectionOptions,
    resourceOptions,
    bindSectionId,
    bindResourceId,
    filteredResourceOptions,
    resolveNodeId,
    selectedNodeRelations,
    graphNodeRows,
    getResourceLabel,
    normalizeListPayload,
    loadBindOptions,
    resetExtractedState,
    resetExtractDialogState,
    showPreviewDialog,
    saving,
    getTypeTagType,
    loadCourses,
    loadGraphData,
    handleSearch,
    handleExtract,
    stopExtract,
    removeEntity,
    handleSave,
    closePreview,
    hasDraft,
    changeCourse,
    simulation,
    svgSelection,
    zoomBehavior,
    d3Lib,
    focusResetTimeoutId,
    focusMotionRunId,
    REDUCED_MOTION_QUERY,
    prefersReducedMotion,
    ensureD3,
    clearFocusResetTimeout,
    interruptGraphMotion,
    resetFocusedNodeVisuals,
    applyFocusedNodeVisuals,
    cancelFocusMotion,
    cleanupGraphMotion,
    focusNode,
    resolveThemeColor,
    renderGraph,
    getNodeColor,
    resetAccount,
    protectUnload,
    stopQa,
    askQuestion,
  };
}
