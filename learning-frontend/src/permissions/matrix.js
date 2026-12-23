export const ROLE_GUARDS = {
  requiresStudent: ["STUDENT"],
  requiresTeacher: ["TEACHER"],
  requiresPodcastAccess: ["STUDENT", "TEACHER"],
  requiresAdmin: ["ADMIN"],
};

const ACCESS_PRESETS = {
  authenticated: { requiresAuth: true },
  rolePendingOnly: { requiresAuth: true, rolePendingOnly: true },
  student: { requiresAuth: true, requiresStudent: true },
  teacher: { requiresAuth: true, requiresTeacher: true },
  admin: { requiresAuth: true, requiresAdmin: true },
  podcast: { requiresAuth: true, requiresPodcastAccess: true },
};

export const accessMeta = (...presetNames) =>
  presetNames.reduce((meta, presetName) => {
    const preset = ACCESS_PRESETS[presetName];
    if (!preset) {
      if (import.meta.env.DEV) {
        console.warn(`[PERMISSION] Unknown access preset: ${presetName}`);
      }
      return meta;
    }
    return {
      ...meta,
      ...preset,
    };
  }, {});
