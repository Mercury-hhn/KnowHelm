import echarts from "@/utils/echarts";
import { onBeforeUnmount, onMounted, ref, watch } from "vue";

/**
 * 简化版图表 hook：封装初始化、响应式更新与销毁。
 */
export function useChart(optionRef, { theme } = {}) {
  const chartRef = ref(null);
  let chartInstance = null;
  let resizeObserver = null;

  const initChart = () => {
    if (!chartRef.value) return;
    chartInstance = echarts.getInstanceByDom(chartRef.value);
    if (!chartInstance) {
      chartInstance = echarts.init(chartRef.value, theme || undefined);
    }
    const option = optionRef.value;
    if (option) {
      chartInstance.setOption(option, true);
    }
  };

  const getChartInstance = () => chartInstance;

  const handleWindowResize = () => {
    chartInstance?.resize();
  };

  const dispose = () => {
    if (resizeObserver) {
      resizeObserver.disconnect();
      resizeObserver = null;
    }
    if (chartInstance) {
      chartInstance.dispose();
      chartInstance = null;
    }
  };

  watch(chartRef, (el) => {
    if (el) {
      initChart();
    }
  });

  onMounted(() => {
    initChart();
    if (chartRef.value && "ResizeObserver" in window) {
      resizeObserver = new ResizeObserver(() => {
        chartInstance?.resize();
      });
      resizeObserver.observe(chartRef.value);
    } else {
      window.addEventListener("resize", handleWindowResize, { passive: true });
    }
  });

  onBeforeUnmount(() => {
    if (!resizeObserver) {
      window.removeEventListener("resize", handleWindowResize);
    }
    dispose();
  });

  watch(
    optionRef,
    (option) => {
      if (chartInstance && option) {
        chartInstance.setOption(option, true);
      }
    },
    { deep: true },
  );

  return {
    chartRef,
    getChartInstance,
  };
}
