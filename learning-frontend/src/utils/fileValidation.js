/**
 * 文件验证工具
 * 修复 FE-SECURITY-02: 文件上传验证缺失
 */

// 最大文件大小：100MB
export const MAX_FILE_SIZE = 100 * 1024 * 1024;

// 允许的MIME类型
export const ALLOWED_MIME_TYPES = {
  pdf: 'application/pdf',
  video: ['video/mp4', 'video/webm', 'video/quicktime'],
  audio: ['audio/mpeg', 'audio/wav', 'audio/ogg'],
  image: ['image/jpeg', 'image/png', 'image/gif', 'image/webp'],
  document: [
    'application/msword',
    'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
    'application/vnd.ms-excel',
    'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    'application/vnd.ms-powerpoint',
    'application/vnd.openxmlformats-officedocument.presentationml.presentation'
  ]
};

// 展平所有允许的MIME类型
export const ALL_ALLOWED_TYPES = [
  ALLOWED_MIME_TYPES.pdf,
  ...ALLOWED_MIME_TYPES.video,
  ...ALLOWED_MIME_TYPES.audio,
  ...ALLOWED_MIME_TYPES.image,
  ...ALLOWED_MIME_TYPES.document
];

/**
 * 验证文件大小
 */
export function validateFileSize(file, maxSize = MAX_FILE_SIZE) {
  if (file.size > maxSize) {
    const sizeMB = Math.round(file.size / 1024 / 1024);
    const maxSizeMB = Math.round(maxSize / 1024 / 1024);
    throw new Error(`文件大小超过限制：${sizeMB}MB > ${maxSizeMB}MB`);
  }
  return true;
}

/**
 * 验证文件MIME类型
 */
export function validateFileMimeType(file, allowedTypes = ALL_ALLOWED_TYPES) {
  if (!allowedTypes.includes(file.type)) {
    throw new Error(`不支持的文件类型：${file.type || '未知'}`);
  }
  return true;
}

/**
 * 清理文件名：移除不安全字符
 */
export function sanitizeFileName(fileName) {
  // 保留扩展名
  const lastDot = fileName.lastIndexOf('.');
  const name = lastDot > 0 ? fileName.substring(0, lastDot) : fileName;
  const ext = lastDot > 0 ? fileName.substring(lastDot) : '';

  // 移除或替换不安全字符
  const safeName = name
    .replace(/[^a-zA-Z0-9一-龥._-]/g, '_') // 允许中文
    .replace(/_{2,}/g, '_') // 合并多个下划线
    .substring(0, 200); // 限制长度

  return safeName + ext;
}

/**
 * 完整验证文件
 */
export function validateFile(file, options = {}) {
  const {
    maxSize = MAX_FILE_SIZE,
    allowedTypes = ALL_ALLOWED_TYPES,
    sanitizeName = true
  } = options;

  // 验证大小
  validateFileSize(file, maxSize);

  // 验证类型
  validateFileMimeType(file, allowedTypes);

  // 清理文件名
  if (sanitizeName) {
    const safeName = sanitizeFileName(file.name);
    return new File([file], safeName, { type: file.type });
  }

  return file;
}

/**
 * 批量验证文件
 */
export function validateFiles(files, options = {}) {
  const results = [];

  for (const file of files) {
    try {
      const validatedFile = validateFile(file, options);
      results.push({
        file: validatedFile,
        originalName: file.name,
        status: 'valid',
        error: null
      });
    } catch (error) {
      results.push({
        file: null,
        originalName: file.name,
        status: 'invalid',
        error: error.message
      });
    }
  }

  return results;
}
