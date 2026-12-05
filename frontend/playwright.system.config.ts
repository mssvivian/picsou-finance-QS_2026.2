import { defineConfig, devices } from '@playwright/test'

/**
 * Testes de SISTEMA (COS482, Trabalho 2): rodam contra a aplicação real (frontend + backend
 * + PostgreSQL, por exemplo via docker compose), nunca no modo demo.
 *
 * A suíte padrão (playwright.config.ts, pasta e2e/) roda em modo demo, com a API simulada
 * no navegador. Por isso esta suíte tem pasta e config próprias e não sobe o dev server.
 *
 * PICSOU_URL é o endereço do FRONTEND (que repassa /api ao backend), nunca o do backend sozinho:
 *   - desenvolvimento (bun run dev + mvn spring-boot:run): https://localhost:5173 (padrão)
 *   - deploy Docker (nginx + Spring): a URL publicada pelo docker compose
 *
 *   E2E_USERNAME=... E2E_PASSWORD=... bun --bun x playwright test -c playwright.system.config.ts
 */
export default defineConfig({
  testDir: './e2e-system',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [['list'], ['html', { outputFolder: 'playwright-report-system', open: 'never' }]],
  use: {
    baseURL: process.env.PICSOU_URL || 'https://localhost:5173',
    ignoreHTTPSErrors: true,
    screenshot: 'on',
    trace: 'retain-on-failure',
  },
  projects: [
    // Faz login uma vez e salva a sessão (ver e2e-system/auth.setup.ts).
    { name: 'setup', testMatch: /auth\.setup\.ts/ },
    {
      name: 'chromium',
      testMatch: /.*\.spec\.ts/,
      dependencies: ['setup'],
      use: { ...devices['Desktop Chrome'], storageState: 'e2e-system/.auth/user.json' },
    },
  ],
})
