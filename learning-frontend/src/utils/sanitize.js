/**
 * HTML内容清理工具
 * SECURITY-002 FIX: 防止XSS攻击
 */

/**
 * 简单的HTML转义
 * @param {String} html - 原始HTML
 * @returns {String} - 转义后的安全文本
 */
export function escapeHtml(html) {
  if (!html) return "";

  const div = document.createElement("div");
  div.textContent = html;
  return div.innerHTML;
}

/**
 * 清理HTML，只保留安全标签
 * @param {String} html - 原始HTML
 * @returns {String} - 清理后的HTML
 */
export function sanitizeHtml(html) {
  if (!html) return "";

  // 允许的标签和属性
  const allowedTags = [
    "p",
    "br",
    "strong",
    "em",
    "u",
    "a",
    "ul",
    "ol",
    "li",
    "h1",
    "h2",
    "h3",
    "h4",
    "h5",
    "h6",
    "blockquote",
    "code",
    "pre",
  ];
  const allowedAttributes = {
    a: ["href", "title", "target"],
    "*": ["class"], // 所有标签都允许class
  };

  // 创建临时DOM
  // Template contents are inert: parsing must not load images or run handlers
  // before the allowlist has removed unsafe elements and attributes.
  const temp = document.createElement("template");
  temp.innerHTML = html;

  // 递归清理
  function cleanNode(node) {
    // 如果是文本节点，直接返回
    if (node.nodeType === 3) {
      return node.cloneNode();
    }

    // 如果不是元素节点，移除
    if (node.nodeType !== 1) {
      return null;
    }

    const tagName = node.tagName.toLowerCase();

    // 如果标签不在白名单，只保留其子节点
    if (!allowedTags.includes(tagName)) {
      const fragment = document.createDocumentFragment();
      Array.from(node.childNodes).forEach((child) => {
        const cleaned = cleanNode(child);
        if (cleaned) fragment.appendChild(cleaned);
      });
      return fragment;
    }

    // 创建新的干净节点
    const cleanElement = document.createElement(tagName);

    // 复制允许的属性
    const allowed = allowedAttributes[tagName] || [];
    const globalAllowed = allowedAttributes["*"] || [];
    [...allowed, ...globalAllowed].forEach((attr) => {
      if (node.hasAttribute(attr)) {
        let value = node.getAttribute(attr);

        // 特殊处理href，防止javascript:协议
        if (attr === "href") {
          if (value && !value.match(/^(https?:\/\/|\/|#)/i)) {
            return; // 跳过危险的协议
          }
        }

        cleanElement.setAttribute(attr, value);
      }
    });

    // 递归处理子节点
    Array.from(node.childNodes).forEach((child) => {
      const cleaned = cleanNode(child);
      if (cleaned) cleanElement.appendChild(cleaned);
    });

    return cleanElement;
  }

  // 清理所有子节点
  const cleanDiv = document.createElement("div");
  Array.from(temp.content.childNodes).forEach((child) => {
    const cleaned = cleanNode(child);
    if (cleaned) cleanDiv.appendChild(cleaned);
  });

  return cleanDiv.innerHTML;
}

/**
 * Vue指令：v-safe-html
 * 用法: <div v-safe-html="userContent"></div>
 */
export const vSafeHtml = {
  mounted(el, binding) {
    el.innerHTML = sanitizeHtml(binding.value);
  },
  updated(el, binding) {
    el.innerHTML = sanitizeHtml(binding.value);
  },
};

/**
 * 清理markdown转换后的HTML
 * @param {String} html - Markdown渲染后的HTML
 * @returns {String} - 清理后的HTML
 */
export function sanitizeMarkdownHtml(html) {
  // Markdown通常更安全，但仍需要清理
  return sanitizeHtml(html);
}

// Backward-compatible names used by existing views.
export const sanitize = sanitizeHtml;
export const sanitizeMarkdown = sanitizeMarkdownHtml;
