import { defineConfig } from '@playwright/test';

const baseURL = 'http://127.0.0.1:4214';
export default defineConfig({
  testDir: './e2e',
  timeout: 45000,
  expect: { timeout: 8000 },
  workers: 1,
  forbidOnly: !!process.env.CI,
  reporter: [['list'], ['html', { open: 'never' }]],
  webServer: {
    command: 'node node_modules/@angular/cli/bin/ng.js serve --configuration e2e --host 127.0.0.1 --port 4214 --no-live-reload',
    url: baseURL, reuseExistingServer: false, timeout: 180000,
    env: { NG_CLI_ANALYTICS: 'false' }
  },
  use: {
    baseURL, browserName: 'chromium', locale: 'pt-BR', timezoneId: 'America/Sao_Paulo',
    serviceWorkers: 'block', screenshot: 'only-on-failure', trace: 'retain-on-failure',
    launchOptions: { executablePath: process.env.MGL_CHROMIUM || undefined }
  },
  projects: [
    { name: 'desktop', testMatch: 'browser.spec.ts', use: { viewport: {width: 1360, height: 850} } },
    { name: 'mobile', testMatch: 'browser.spec.ts', use: { viewport: {width: 360, height: 800}, isMobile: true, hasTouch: true } },
    { name: 'spring', expect: {timeout: 25000}, testMatch: 'spring.spec.ts', use: { trace: 'off', screenshot: 'off' } }
  ]
});
