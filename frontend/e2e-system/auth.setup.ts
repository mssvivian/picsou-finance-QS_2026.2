import { test as setup } from '@playwright/test'

/**
 * Login único da suíte de sistema. Os testes reaproveitam a sessão (cookies + localStorage)
 * via storageState, por dois motivos:
 *  - o backend limita o login a 5 tentativas a cada 15 min (Bucket4j); logar em cada teste
 *    esgota o limite já no 5º teste;
 *  - no primeiro acesso, o app abre um modal ("Choisis le style de ta sidebar") que cobre a
 *    página; aqui ele é marcado como já visto, como faria um usuário que já o dispensou.
 */
export const STORAGE_STATE = 'e2e-system/.auth/user.json'

const USERNAME = process.env.E2E_USERNAME
const PASSWORD = process.env.E2E_PASSWORD

setup('login', async ({ page }) => {
  setup.skip(!USERNAME || !PASSWORD, 'Defina E2E_USERNAME e E2E_PASSWORD de um usuário da instância sob teste')

  await page.addInitScript(() => {
    localStorage.setItem('picsou-locale', 'fr')
    localStorage.setItem(
      'picsou-app',
      JSON.stringify({ state: { hasSeenSidebarStylePrompt: true, sidebarStyle: 'current' }, version: 0 }),
    )
  })
  await page.goto('/login')
  await page.locator('#username').fill(USERNAME!)
  await page.locator('#password').fill(PASSWORD!)
  await page.getByRole('button', { name: 'Se connecter', exact: true }).click()
  await page.waitForURL((url) => !url.pathname.startsWith('/login'))

  await page.context().storageState({ path: STORAGE_STATE })
})
