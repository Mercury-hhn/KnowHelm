const HTML_ESCAPE_MAP = {
  "&": "&amp;",
  "<": "&lt;",
  ">": "&gt;",
  '"': "&quot;",
  "'": "&#39;",
};

/**
 * 转义 HTML 特殊字符，避免 v-html 注入。
 */
export function escapeHtml(value) {
  return String(value ?? "").replace(
    /[&<>"']/g,
    (ch) => HTML_ESCAPE_MAP[ch] || ch,
  );
}

/**
 * 将文本渲染为“安全的”轻量富文本：
 * - 先转义 HTML（防 XSS）
 * - 再支持少量 markdown-like 语法：**bold**, *italic*, `code`
 * - 默认保留换行（\n -> <br>）
 */
export function formatSimpleRichText(value, options = {}) {
  const { preserveLineBreaks = true } = options;
  let text = escapeHtml(value);
  text = text.replace(/\*\*(.+?)\*\*/g, "<strong>$1</strong>");
  text = text.replace(/`(.+?)`/g, "<code>$1</code>");
  text = text.replace(/\*(.+?)\*/g, "<em>$1</em>");
  if (preserveLineBreaks) {
    text = text.replace(/\n/g, "<br>");
  }
  return text;
}
