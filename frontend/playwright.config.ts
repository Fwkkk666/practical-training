import { defineConfig } from '@playwright/test'

const screens = [
  { width: 1440, height: 900, mobile: false },
  { width: 768, height: 900, mobile: true },
  { width: 390, height: 844, mobile: true },
  { width: 360, height: 800, mobile: true },
] as const

export default defineConfig({
  testDir: './e2e',
  testMatch: '**/*.e2e.ts',
  timeout: 45_000,
  workers: 2,
  reporter: process.env.PW_JSON_REPORT
    ? [['list'], ['json', { outputFile: process.env.PW_JSON_REPORT }]]
    : 'list',
  use: { baseURL: process.env.PW_BASE_URL ?? 'http://127.0.0.1:8080', browserName: 'chromium' },
  projects: screens.flatMap(({ width, height, mobile }) =>
    (['no-preference', 'reduce'] as const).map(reducedMotion => ({
      name: `${width}-${reducedMotion}`,
      use: { viewport: { width, height }, reducedMotion, hasTouch: mobile, isMobile: mobile },
    })),
  ),
})
