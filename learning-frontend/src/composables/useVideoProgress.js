/**
 * 视频进度追踪 Composable
 *
 * 功能：
 * - 自动保存视频播放进度到后端
 * - 恢复上次播放位置
 * - 本地缓存 + 服务端持久化
 */

import { ref, onMounted, onUnmounted } from "vue";
import http from "@/api/http";

const STORAGE_KEY_PREFIX = "video_progress_";
const SAVE_DEBOUNCE_MS = 2000;

export function useVideoProgress(resourceId) {
  const currentTime = ref(0);
  const duration = ref(0);
  const completed = ref(false);
  const loading = ref(true);
  const error = ref(null);

  let saveTimeout = null;

  /**
   * 从服务端加载进度
   */
  const loadProgress = async () => {
    if (!resourceId) {
      loading.value = false;
      return;
    }

    loading.value = true;
    error.value = null;

    try {
      // 先尝试从本地缓存读取
      const cached = localStorage.getItem(`${STORAGE_KEY_PREFIX}${resourceId}`);
      if (cached) {
        const data = JSON.parse(cached);
        currentTime.value = data.currentTime || 0;
        duration.value = data.duration || 0;
        completed.value = data.completed || false;
      }

      // 从服务端获取最新进度
      const { data } = await http.get(
        `/api/learn/video/${resourceId}/progress`,
      );

      if (data?.data) {
        const serverData = data.data;
        // 如果服务端进度更新，使用服务端数据
        if (serverData.currentTime > currentTime.value) {
          currentTime.value = serverData.currentTime;
          duration.value = serverData.duration || duration.value;
          completed.value = serverData.completed || false;

          // 更新本地缓存
          saveToLocal(serverData);
        }
      }
    } catch (err) {
      console.warn("加载视频进度失败:", err);
      error.value = err.message;
    } finally {
      loading.value = false;
    }
  };

  /**
   * 保存进度到本地存储
   */
  const saveToLocal = (data) => {
    try {
      localStorage.setItem(
        `${STORAGE_KEY_PREFIX}${resourceId}`,
        JSON.stringify({
          currentTime: data.currentTime,
          duration: data.duration,
          completed: data.completed,
          updatedAt: Date.now(),
        }),
      );
    } catch (err) {
      console.warn("保存本地进度失败:", err);
    }
  };

  /**
   * 保存进度到服务端
   */
  const saveToServer = async (data) => {
    if (!resourceId) return;

    try {
      await http.post(`/api/learn/video/${resourceId}/progress`, {
        currentTime: data.currentTime,
        duration: data.duration,
        completed: data.completed,
      });
    } catch (err) {
      console.warn("保存服务端进度失败:", err);
    }
  };

  /**
   * 更新进度（带防抖）
   */
  const updateProgress = (data) => {
    currentTime.value = data.currentTime;
    duration.value = data.duration;
    completed.value = data.completed || false;

    // 保存到本地
    saveToLocal(data);

    // 防抖保存到服务端
    if (saveTimeout) {
      clearTimeout(saveTimeout);
    }
    saveTimeout = setTimeout(() => {
      saveToServer(data);
    }, SAVE_DEBOUNCE_MS);
  };

  /**
   * 立即保存进度（用于页面离开时）
   */
  const saveImmediately = () => {
    if (saveTimeout) {
      clearTimeout(saveTimeout);
      saveTimeout = null;
    }

    if (currentTime.value > 0) {
      saveToServer({
        currentTime: currentTime.value,
        duration: duration.value,
        completed: completed.value,
      });
    }
  };

  /**
   * 标记为已完成
   */
  const markCompleted = async () => {
    completed.value = true;
    await saveToServer({
      currentTime: duration.value,
      duration: duration.value,
      completed: true,
    });
  };

  /**
   * 获取开始播放位置
   */
  const getStartTime = () => {
    // 如果已完成，从头开始
    if (completed.value) {
      return 0;
    }
    // 否则从上次位置开始（减去 5 秒以便用户回忆）
    return Math.max(0, currentTime.value - 5);
  };

  /**
   * 计算完成百分比
   */
  const getProgress = () => {
    if (duration.value === 0) return 0;
    return Math.min(
      100,
      Math.round((currentTime.value / duration.value) * 100),
    );
  };

  // 页面离开时保存
  const handleBeforeUnload = () => {
    saveImmediately();
  };

  onMounted(() => {
    loadProgress();
    window.addEventListener("beforeunload", handleBeforeUnload);
  });

  onUnmounted(() => {
    saveImmediately();
    window.removeEventListener("beforeunload", handleBeforeUnload);
    if (saveTimeout) {
      clearTimeout(saveTimeout);
    }
  });

  return {
    currentTime,
    duration,
    completed,
    loading,
    error,
    updateProgress,
    saveImmediately,
    markCompleted,
    getStartTime,
    getProgress,
    reload: loadProgress,
  };
}

export default useVideoProgress;
