import { ElMessage, ElMessageBox } from "element-plus";
import { translate as t } from "../i18n";

const DEFAULT_OFFSET = 80;
const DEFAULT_DURATION = 2200;

const showMessage = (type, message, options = {}) => {
  if (!type || !message) return;

  const {
    duration = DEFAULT_DURATION,
    offset = DEFAULT_OFFSET,
    showClose,
    showIcon,
    customClass = "",
    icon,
  } = options;

  const normalizedType = ["success", "warning", "info", "error"].includes(type)
    ? type
    : "info";
  const finalShowIcon = showIcon ?? true;
  const finalShowClose = showClose ?? normalizedType === "error";

  ElMessage.closeAll();

  // Merge customClass with our premium class
  const finalCustomClass = `premium-message ${customClass || ""}`.trim();

  ElMessage[normalizedType]?.({
    message,
    offset,
    duration,
    showClose: finalShowClose,
    showIcon: finalShowIcon,
    customClass: finalCustomClass,
    icon,
  });
};

const notify = (typeOrOptions, maybeMessage, maybeOptions) => {
  if (!typeOrOptions) return;

  // Support notify('success', 'message', { duration })
  if (typeof typeOrOptions === "string") {
    const type = typeOrOptions;
    const message =
      typeof maybeMessage === "string" ? maybeMessage : maybeMessage?.message;
    const options =
      (typeof maybeMessage === "object" &&
      !Array.isArray(maybeMessage) &&
      !message
        ? maybeMessage
        : maybeOptions) || {};
    showMessage(type, message, options);
    return;
  }

  // Support notify({ type: 'success', message: 'message', duration: 3000 })
  if (typeof typeOrOptions === "object") {
    const { type, message, ...rest } = typeOrOptions;
    showMessage(type, message, rest);
  }
};

["success", "warning", "info", "error"].forEach((level) => {
  notify[level] = (message, options) => showMessage(level, message, options);
});

// 便捷函数导出
const showSuccess = (message, options) =>
  showMessage("success", message, options);
const showError = (message, options) => showMessage("error", message, options);
const showWarning = (message, options) =>
  showMessage("warning", message, options);
const showInfo = (message, options) => showMessage("info", message, options);

const confirmAction = async (message, options = {}) => {
  if (!message) return false;

  const {
    title = t("common.confirm.title"),
    confirmButtonText = t("common.confirm.confirm"),
    cancelButtonText = t("common.confirm.cancel"),
    type = "warning",
    customClass = "",
  } = options;

  try {
    await ElMessageBox.confirm(message, title, {
      confirmButtonText,
      cancelButtonText,
      type,
      customClass: `premium-confirm ${customClass || ""}`.trim(),
    });
    return true;
  } catch {
    return false;
  }
};

export { notify, showSuccess, showError, showWarning, showInfo, confirmAction };
export default notify;
