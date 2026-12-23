export const ok = (data) => ({
  code: 0,
  msg: 'ok',
  data
});

export const fulfillApi = async (route, data, status = 200) => {
  await route.fulfill({
    status,
    contentType: 'application/json',
    body: JSON.stringify(ok(data))
  });
};

export const seedSession = async (page, profile) => {
  const now = Date.now();
  const payload = {
    id: profile.id || 1,
    username: profile.username || 'demo',
    nickname: profile.nickname || profile.username || 'demo',
    role: profile.role || 'STUDENT',
    ...profile
  };

  await page.addInitScript(({ sessionProfile, expiresAt }) => {
    window.localStorage.setItem('locale', 'zh-CN');
    window.localStorage.setItem('learning_token', 'playwright-token');
    window.localStorage.setItem('learning_refresh_token', 'playwright-refresh-token');
    window.localStorage.setItem('learning_token_expire_at', String(expiresAt));
    window.localStorage.setItem('learning_refresh_expire_at', String(expiresAt + 7 * 24 * 60 * 60 * 1000));
    window.localStorage.setItem('learning_profile', JSON.stringify(sessionProfile));
  }, {
    sessionProfile: payload,
    expiresAt: now + 60 * 60 * 1000
  });
};
