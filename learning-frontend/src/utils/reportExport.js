/**
 * 报表导出工具函数
 * 用于从后端API下载报告文件（DOCX格式）
 */

import http from "@/api/http";
import { translate as t } from "@/i18n";

export function resolveFilenameFromDisposition(
  contentDisposition,
  fallbackName,
) {
  if (!contentDisposition) {
    return fallbackName;
  }
  const matches = contentDisposition.match(
    /filename\*?=(?:UTF-8'')?([^;\n]+)/i,
  );
  if (matches && matches[1]) {
    return decodeURIComponent(matches[1].replace(/['"]/g, ""));
  }
  return fallbackName;
}

/**
 * 下载学生学习报告
 * @param {string} period - 统计周期，默认"本月"
 */
export async function downloadStudentReport(period = "本月") {
  try {
    const response = await http.get("/api/export/student/report", {
      params: { period },
      responseType: "blob",
    });

    const contentDisposition = response.headers["content-disposition"];
    const filename = resolveFilenameFromDisposition(
      contentDisposition,
      t("reportExport.filenames.student", { date: formatDate() }),
    );

    downloadBlob(response.data, filename);
    return { success: true, filename };
  } catch (error) {
    console.error("下载学生报告失败:", error);
    throw error;
  }
}

/**
 * 下载教师教学分析报告
 * @param {string} period - 统计周期，默认"本月"
 */
export async function downloadTeacherReport(period = "本月") {
  try {
    const response = await http.get("/api/export/teacher/report", {
      params: { period },
      responseType: "blob",
    });

    const contentDisposition = response.headers["content-disposition"];
    const filename = resolveFilenameFromDisposition(
      contentDisposition,
      t("reportExport.filenames.teacher", { date: formatDate() }),
    );

    downloadBlob(response.data, filename);
    return { success: true, filename };
  } catch (error) {
    console.error("下载教师报告失败:", error);
    throw error;
  }
}

/**
 * 通用Blob文件下载
 * @param {Blob} blob - 文件内容
 * @param {string} filename - 文件名
 */
export function downloadBlob(blob, filename) {
  const url = window.URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.setAttribute("download", filename);
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  window.URL.revokeObjectURL(url);
}

/**
 * 格式化当前日期为YYYYMMDD格式
 */
function formatDate() {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");
  return `${year}${month}${day}`;
}

export default {
  downloadStudentReport,
  downloadTeacherReport,
};
