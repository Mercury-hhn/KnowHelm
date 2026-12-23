/**
 * CSRF令牌管理工具
 * 修复 FE-SECURITY-04: 缺少CSRF保护
 */

/**
 * 从meta标签或cookie中获取CSRF令牌
 */
export function getCsrfToken() {
  // 优先从meta标签获取（如果后端在HTML中设置）
  const metaToken = document.querySelector('meta[name="csrf-token"]')?.getAttribute('content');
  if (metaToken) {
    return metaToken;
  }

  // 从cookie获取（名称与后端约定）
  const cookieToken = getCookie('XSRF-TOKEN');
  if (cookieToken) {
    return decodeURIComponent(cookieToken);
  }

  return null;
}

/**
 * 从cookie中读取值
 */
function getCookie(name) {
  const value = `; ${document.cookie}`;
  const parts = value.split(`; ${name}=`);
  if (parts.length === 2) {
    return parts.pop().split(';').shift();
  }
  return null;
}

/**
 * 设置CSRF令牌到sessionStorage（备用方案）
 */
export function setCsrfToken(token) {
  if (token) {
    sessionStorage.setItem('csrf_token', token);
  }
}

/**
 * 从sessionStorage获取CSRF令牌（备用方案）
 */
export function getCsrfTokenFromStorage() {
  return sessionStorage.getItem('csrf_token');
}

/**
 * 清除CSRF令牌
 */
export function clearCsrfToken() {
  sessionStorage.removeItem('csrf_token');
}
