import { defineConfig, devices } from '@playwright/test'
import path from 'node:path'

const baseURL = process.env.E2E_BASE_URL || 'https://127.0.0.1:5189'
const evidenceDir = path.join(
  process.env.ENTREGA2_OUTPUT_DIR || path.resolve('test-results/emprestimos-paulo'),
  '04-testes-sistema',
)

export default defineConfig({
  testDir: '.',
  testMatch: 'loan-amortization.spec.ts',
  workers: 1,
  timeout: 45_000,
  expect: { timeout: 10_000 },
  outputDir: path.join(evidenceDir, 'resultados'),
  reporter: [
    ['list'],
    ['html', { outputFolder: path.join(evidenceDir, 'playwright-report'), open: 'never' }],
    ['json', { outputFile: path.join(evidenceDir, 'resultados.json') }],
  ],
  use: {
    baseURL,
    locale: 'en-US',
    ignoreHTTPSErrors: process.env.ENTREGA2_LOCAL_TLS === '1' &&
      new URL(baseURL).hostname === '127.0.0.1',
    screenshot: 'on',
    trace: 'retain-on-failure',
  },
  projects: [{ name: 'chrome-real', use: { ...devices['Desktop Chrome'], channel: 'chrome' } }],
})
