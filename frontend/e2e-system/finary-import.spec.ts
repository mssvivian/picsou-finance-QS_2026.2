import { test, expect, type Page } from '@playwright/test'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

/**
 * Teste de sistema (E2E): importação de arquivo Finary (.xlsx), RF "importar contas e
 * transações do Finary". Responsável: Vivian Souza.
 *
 * Roda contra a aplicação real; o caminho completo é navegador → nginx/Vite → Spring →
 * FinaryImportService → PostgreSQL. Automatiza o caso manual dd-3 do TestLink.
 */

const here = path.dirname(fileURLToPath(import.meta.url))
const VALID_FILE = path.join(here, 'fixtures', 'finary_e2e.xlsx')
const INVALID_FILE = path.join(here, 'fixtures', 'nao_e_planilha.xlsx')

const USERNAME = process.env.E2E_USERNAME
const PASSWORD = process.env.E2E_PASSWORD

test.skip(!USERNAME || !PASSWORD, 'Defina E2E_USERNAME e E2E_PASSWORD de um usuário da instância sob teste')

/** IDs de contas criadas pelo teste, apagadas no afterEach para a suíte ser repetível. */
let createdAccountIds: number[] = []

async function openFinaryTab(page: Page) {
  await page.goto('/sync?tab=finary')
  await expect(page.getByText('Importer un fichier Finary (.xlsx)').first()).toBeVisible()
}

/**
 * Registra um print da tela no relatório HTML (anexo do teste) e em test-results, com um nome
 * numerado na ordem do fluxo, para a documentação (Vivian - Documentação Testes/entrega2/testes_integracao_e_sistema/prints/sistema_e2e).
 */
async function registrar(page: Page, nome: string) {
  const arquivo = test.info().outputPath(`${nome}.png`)
  await page.screenshot({ path: arquivo, fullPage: true })
  await test.info().attach(nome, { path: arquivo, contentType: 'image/png' })
}

/** Cartão de mapeamento da conta Finary com o nome dado (passo 2 do assistente). */
function mappingCard(page: Page, finaryName: string) {
  return page
    .locator('[data-slot="card"]')
    .filter({ has: page.getByText(finaryName, { exact: true }) })
    .filter({ has: page.getByRole('button', { name: 'Ignorer' }) })
}

// A sessão já vem autenticada pelo projeto "setup" (auth.setup.ts, storageState).
test.beforeEach(() => {
  createdAccountIds = []
})

test.afterEach(async ({ page }) => {
  for (const id of createdAccountIds) {
    await page.request.delete(`/api/accounts/${id}`)
  }
})

test('importa .xlsx do Finary: cria uma conta, ignora outra e mostra a conta em Comptes', async ({ page }) => {
  await openFinaryTab(page)
  await registrar(page, 'e2e_01_passo1_upload')

  // Passo 1: upload. O preview tem de ir como multipart (regressão da issue #2, HTTP 415).
  const previewResponse = page.waitForResponse((r) => r.url().includes('/api/finary/preview'))
  await page.locator('input[type="file"][accept=".xlsx"]').setInputFiles(VALID_FILE)
  const preview = await previewResponse
  expect(preview.status()).toBe(200)
  expect(preview.request().headers()['content-type']).toContain('multipart/form-data')

  // Passo 2: mapeamento. As duas contas da planilha aparecem com a contagem de transações.
  const conta = mappingCard(page, 'E2E Conta Finary')
  const poupanca = mappingCard(page, 'E2E Poupanca Finary')
  await expect(conta).toBeVisible()
  await expect(conta.getByText('2 tx')).toBeVisible()
  await expect(poupanca.getByText('0 tx')).toBeVisible()
  await registrar(page, 'e2e_02_passo2_mapeamento')

  // A ação padrão é CREATE_NEW; a poupança passa para SKIP.
  await poupanca.getByRole('button', { name: 'Ignorer' }).click()
  await registrar(page, 'e2e_03_passo2_poupanca_ignorada')

  const importResponse = page.waitForResponse((r) => r.url().includes('/api/finary/import'))
  await page.getByRole('button', { name: 'Importer', exact: true }).click()
  const imported = await importResponse
  expect(imported.status()).toBe(200)
  const body = await imported.json()
  createdAccountIds = body.importedAccounts.map((a: { id: number }) => a.id)

  // Passo 3: resultado.
  expect(body).toMatchObject({ accountsCreated: 1, accountsSkipped: 1, transactionsImported: 2 })
  await expect(page.locator('div', { hasText: /^1Comptes créés$/ })).toBeVisible()
  await expect(page.locator('div', { hasText: /^2Transactions importées$/ })).toBeVisible()
  await registrar(page, 'e2e_04_passo3_resultado')

  // A conta criada existe de verdade no backend e aparece na tela de contas.
  await page.goto('/accounts')
  await expect(page.getByText('E2E Conta Finary').first()).toBeVisible()
  await expect(page.getByText('E2E Poupanca Finary')).toHaveCount(0)
  await registrar(page, 'e2e_05_comptes_conta_criada')
})

test('arquivo que não é planilha: mostra erro e não sai do passo 1', async ({ page }) => {
  await openFinaryTab(page)

  const previewResponse = page.waitForResponse((r) => r.url().includes('/api/finary/preview'))
  await page.locator('input[type="file"][accept=".xlsx"]').setInputFiles(INVALID_FILE)
  expect((await previewResponse).status()).toBe(400)

  await expect(page.getByText("That file isn't a valid Excel spreadsheet (.xlsx).")).toBeVisible()
  await expect(page.getByText('Importer un fichier Finary (.xlsx)').first()).toBeVisible()
  await expect(page.getByText('Mappage')).toHaveCount(0)
  await registrar(page, 'e2e_06_erro_arquivo_invalido')
})

/**
 * Requisito não funcional (Segurança/Resistência RQ-SE-3; Capacidade ED-4): o servidor aceita
 * planilhas de até 10 MB (`spring.servlet.multipart.max-file-size`) e rejeita as maiores com
 * 413 antes de processar. Os casos seguem a análise de valor limite L8 de TECNICA_FUNCIONAL.md.
 *
 * O corpo é lixo aleatório com extensão .xlsx: se o tamanho for aceito, o backend responde 400
 * ("não é planilha"); se não for, o proxy ou o Spring respondem 413. Assim o teste observa só o
 * limite de tamanho, sem depender do conteúdo.
 */
test.describe('limite de tamanho do upload (não funcional)', () => {
  const MB = 1024 * 1024

  async function uploadOfSize(page: Page, bytes: number) {
    const buffer = Buffer.alloc(bytes, 0x41)
    return page.request.post('/api/finary/preview', {
      multipart: { file: { name: 'grande.xlsx', mimeType: 'application/octet-stream', buffer } },
    })
  }

  test('L8: arquivo pequeno (500 KB) chega ao backend e é recusado só pelo conteúdo', async ({ page }) => {
    expect((await uploadOfSize(page, 500 * 1024)).status()).toBe(400)
  })

  test('L8: arquivo de 5 MB, dentro do limite de 10 MB, chega ao backend', async ({ page }) => {
    // DEFEITO (só no deploy Docker): o nginx (docker/nginx.conf) não define client_max_body_size,
    // cujo padrão é 1 MB, e responde 413 a qualquer upload acima disso. Ver a issue #24 no GitHub
    // (defeito do deploy). No ambiente de desenvolvimento (Vite → Spring) não há nginx e o requisito é atendido.
    const server = (await page.request.get('/api/setup/status')).headers()['server'] ?? ''
    test.fail(server.includes('nginx'), 'Defeito: nginx corta uploads acima de 1 MB (client_max_body_size padrão)')
    expect((await uploadOfSize(page, 5 * MB)).status()).toBe(400)
  })

  test('L8: arquivo de 10 MB + 1 byte é rejeitado com 413', async ({ page }) => {
    expect((await uploadOfSize(page, 10 * MB + 1)).status()).toBe(413)
  })
})
