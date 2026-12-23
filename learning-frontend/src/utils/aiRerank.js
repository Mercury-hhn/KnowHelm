import http from "../api/http";
import { trackEvent } from "./analytics";

/**
 * 调用后端 AI rerank 接口，对候选列表进行重排。
 * 返回值包含 `reranked` 数组（若为 null 则表示保持原顺序）以及状态标记。
 */
export const requestRerank = async (scene, candidates) => {
  const candidateCount = Array.isArray(candidates) ? candidates.length : 0;
  if (!candidateCount || candidateCount <= 1) {
    return { reranked: null, status: "skip", candidates: candidateCount };
  }

  try {
    const { data } = await http.post(
      "/api/ai/recommend/rerank",
      {
        scene,
        candidates,
      },
      { silentHttpError: true },
    );
    const reranked = Array.isArray(data.data) ? data.data : [];
    if (!reranked.length) {
      trackEvent("ai_rerank", {
        scene,
        status: "skip",
        candidates: candidateCount,
        returned: 0,
      });
      return { reranked: null, status: "skip", candidates: candidateCount };
    }
    trackEvent("ai_rerank", {
      scene,
      status: "success",
      candidates: candidateCount,
      returned: reranked.length,
      reasons: reranked.filter((item) => Boolean(item.aiReason)).length,
    });
    return { reranked, status: "success", candidates: candidateCount };
  } catch (error) {
    trackEvent("ai_rerank", {
      scene,
      status: "error",
      candidates: candidateCount,
      message: error?.message || "unknown",
    });
    return {
      reranked: null,
      status: "error",
      error,
      candidates: candidateCount,
    };
  }
};

export default requestRerank;
