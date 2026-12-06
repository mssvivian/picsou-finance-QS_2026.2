import { test, expect, type Page } from '@playwright/test'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

/**
 * Testes de sistema (E2E): importação CSV de transações de investimento (`TransactionRowMapper`).
 * Disciplina: COS482 — Qualidade de Software (Trabalho 2) | Autor: Arthur Monteiro Senra.
 *
 * Roda contra a aplicação real (sem modo demo):
 *   Chromium (Playwright) → Vite Frontend (:5173) → Spring Boot (:8080) →
 *   TransactionImportController → TransactionImportService → TransactionRowMapper →
 *   HoldingComputeService → PostgreSQL 16.
 *
 * Automatiza os 5 casos manuais do TestLink (TC-01 a TC-05) e o requisito de elegibilidade
 * de conta (RF-01 a RF-08, docs/features/csv-transaction-import.md).
 *
 * Orçamento de rate limit (Bucket4j syncBuckets = 10 req/min por IP):
 *   E2E-01..E2E-05 fazem 2 requisições de importação cada (preview + execute) = 10 req;
 *   E2E-06 valida na interface que conta CHECKING não exibe "Importer CSV" = 0 req.
 *   Total = 10 requisições, respeitando integralmente a proteção real do servidor.
 */

const here = path.dirname(fileURLToPath(import.meta.url))
const fixture = (name: string) => path.join(here, 'fixtures', name)

const USERNAME = process.env.E2E_USERNAME
const PASSWORD = process.env.E2E_PASSWORD

test.skip(!USERNAME || !PASSWORD, 'Defina E2E_USERNAME e E2E_PASSWORD de um usuário da instância sob teste')

interface CreatedAccount {
  id: number
  name: string
  type: string
  currency: string
}

interface PersistedTransaction {
  id: number
  date: string
  description: string
  amount: number
  txType: string
  ticker: string
  name: string | null
  quantity: number
  pricePerUnit: number
  fees: number
  isManual: boolean
  nativeCurrency: string
}

let createdAccountIds: number[] = []

async function createAccount(page: Page, name: string, type: 'PEA' | 'CHECKING'): Promise<CreatedAccount> {
  const res = await page.request.post('/api/accounts', {
    data: {
      name,
      type,
      provider: 'E2E Broker',
      currency: 'EUR',
      currentBalance: 0,
      isManual: true,
      color: '#6366f1',
    },
  })
  expect(res.status()).toBe(201)
  const account = (await res.json()) as CreatedAccount
  createdAccountIds.push(account.id)
  return account
}

async function fetchTransactions(page: Page, accountId: number): Promise<PersistedTransaction[]> {
  const res = await page.request.get(`/api/accounts/${accountId}/transactions`)
  expect(res.status()).toBe(200)
  return (await res.json()) as PersistedTransaction[]
}

async function registrar(page: Page, nome: string) {
  const arquivo = test.info().outputPath(`${nome}.png`)
  await page.screenshot({ path: arquivo, fullPage: true })
  await test.info().attach(nome, { path: arquivo, contentType: 'image/png' })
}

async function openImportModal(page: Page, accountId: number) {
  await page.goto(`/accounts/${accountId}`)
  const openBtn = page.getByRole('button', { name: 'Importer CSV' })
  await expect(openBtn).toBeVisible()
  await openBtn.click()
  await expect(page.getByText('Importer des transactions depuis un CSV')).toBeVisible()
}

async function uploadCsvAndWaitForPreview(page: Page, accountId: number, csvPath: string) {
  const previewPromise = page.waitForResponse(
    (r) => r.url().includes(`/api/accounts/${accountId}/transactions/import/preview`) && r.request().method() === 'POST',
  )
  await page.locator('input[type="file"][accept=".csv,text/csv"]').setInputFiles(csvPath)
  const previewRes = await previewPromise
  expect(previewRes.status()).toBe(200)
  expect(previewRes.request().headers()['content-type']).toContain('multipart/form-data')
  await expect(page.getByText('Associer les colonnes')).toBeVisible()
  return previewRes
}

async function confirmImportAndWait(page: Page, accountId: number) {
  const importPromise = page.waitForResponse(
    (r) =>
      r.url().endsWith(`/api/accounts/${accountId}/transactions/import`) &&
      r.request().method() === 'POST',
  )
  await page.getByRole('button', { name: 'Importer', exact: true }).click()
  const importRes = await importPromise
  expect(importRes.status()).toBe(201)
  return importRes
}

test.beforeEach(() => {
  createdAccountIds = []
})

test.afterEach(async ({ page }) => {
  for (const id of createdAccountIds) {
    await page.request.delete(`/api/accounts/${id}`)
  }
})

/**
 * E2E-01 (TC-01 | RF-01, RF-03, RF-07):
 * Importação completa com mapeamento válido (BUY AAPL + SELL MSFT), validando as 3 etapas
 * do modal, as respostas HTTP 200/201, o resumo na tela e a persistência real em transações e holdings.
 */
test('E2E-01 (TC-01): importa CSV completo com BUY e SELL e atualiza transações e posições', async ({ page }) => {
  const account = await createAccount(page, 'E2E PEA TC01', 'PEA')
  await openImportModal(page, account.id)
  await registrar(page, 'e2e_01_passo1_upload')

  await uploadCsvAndWaitForPreview(page, account.id, fixture('csv_tc01_caminho_feliz.csv'))
  await expect(page.getByText('Aperçu (2 lignes)')).toBeVisible()
  await registrar(page, 'e2e_02_passo2_mapeamento')

  const importRes = await confirmImportAndWait(page, account.id)
  const body = await importRes.json()
  expect(body).toMatchObject({ imported: 2, skipped: 0, errors: [] })
  await expect(page.getByText('2 transactions importées')).toBeVisible()
  await registrar(page, 'e2e_03_passo3_resultado')

  await page.getByRole('button', { name: 'Terminé' }).click()
  await expect(page.getByText('Apple Inc.').first()).toBeVisible()
  await expect(page.getByText('AAPL').first()).toBeVisible()
  await registrar(page, 'e2e_04_conta_com_transacoes_e_holdings')

  const txs = await fetchTransactions(page, account.id)
  expect(txs).toHaveLength(2)
  const buy = txs.find((t) => t.ticker === 'AAPL')!
  const sell = txs.find((t) => t.ticker === 'MSFT')!
  expect(buy).toMatchObject({
    date: '2026-03-15',
    txType: 'BUY',
    quantity: 10,
    pricePerUnit: 150,
    fees: 5,
    amount: -1505,
    nativeCurrency: 'USD',
    isManual: true,
  })
  expect(sell).toMatchObject({
    date: '2026-03-16',
    txType: 'SELL',
    quantity: 5,
    pricePerUnit: 420,
    fees: 2.5,
    amount: 2097.5,
    nativeCurrency: 'USD',
    isManual: true,
  })
})

/**
 * E2E-02 (TC-02 | RF-03, RF-08):
 * Rejeição por linha de quantidades inválidas (0, -5 e vazia) sem abortar o assistente,
 * exibindo os erros por linha no passo 3 e sem gravar transações inválidas no banco.
 */
test('E2E-02 (TC-02): rejeita quantidades zero, negativa e vazia exibindo erro por linha', async ({ page }) => {
  const account = await createAccount(page, 'E2E PEA TC02', 'PEA')
  await openImportModal(page, account.id)

  await uploadCsvAndWaitForPreview(page, account.id, fixture('csv_tc02_quantidade_invalida.csv'))
  const importRes = await confirmImportAndWait(page, account.id)
  const body = await importRes.json()

  expect(body.imported).toBe(0)
  expect(body.skipped).toBe(3)
  expect(body.errors).toEqual([
    { rowNumber: 2, message: 'Missing or non-positive quantity' },
    { rowNumber: 3, message: 'Missing or non-positive quantity' },
    { rowNumber: 4, message: 'Missing or non-positive quantity' },
  ])

  await expect(page.getByText('0 transactions importées')).toBeVisible()
  await expect(page.getByText('3 lignes ignorées')).toBeVisible()
  await expect(page.getByText('Ligne 2: Missing or non-positive quantity')).toBeVisible()
  await expect(page.getByText('Ligne 3: Missing or non-positive quantity')).toBeVisible()
  await expect(page.getByText('Ligne 4: Missing or non-positive quantity')).toBeVisible()
  await registrar(page, 'e2e_05_tc02_erros_quantidade')

  expect(await fetchTransactions(page, account.id)).toHaveLength(0)
})

/**
 * E2E-03 (TC-03 | RF-02):
 * Dedução automática de BUY/SELL pelo sinal do montante quando a coluna Side está em branco
 * (-1500 -> BUY, +2000 -> SELL, -380 -> BUY).
 */
test('E2E-03 (TC-03): deduz BUY/SELL pelo sinal do montante quando Side está vazio', async ({ page }) => {
  const account = await createAccount(page, 'E2E PEA TC03', 'PEA')
  await openImportModal(page, account.id)

  await uploadCsvAndWaitForPreview(page, account.id, fixture('csv_tc03_deducao_operacao.csv'))
  const importRes = await confirmImportAndWait(page, account.id)
  expect(await importRes.json()).toMatchObject({ imported: 3, skipped: 0 })
  await expect(page.getByText('3 transactions importées')).toBeVisible()
  await registrar(page, 'e2e_06_tc03_deducao_side')

  const txs = await fetchTransactions(page, account.id)
  expect(txs).toHaveLength(3)
  expect(txs.find((t) => t.ticker === 'AAPL')?.txType).toBe('BUY')
  expect(txs.find((t) => t.ticker === 'MSFT')?.txType).toBe('SELL')
  expect(txs.find((t) => t.ticker === 'AMZN')?.txType).toBe('BUY')
})

/**
 * E2E-04 (TC-04 | RF-04, RF-07):
 * Cálculo reverso do preço unitário com taxas embutidas (checkbox feesIncluded marcado na UI),
 * para BUY ((-105, taxa 5, qty 10) -> price 10) e SELL ((95, taxa 5, qty 10) -> price 10).
 */
test('E2E-04 (TC-04): calcula preço unitário reverso quando taxas estão embutidas no montante', async ({ page }) => {
  const account = await createAccount(page, 'E2E PEA TC04', 'PEA')
  await openImportModal(page, account.id)

  await uploadCsvAndWaitForPreview(page, account.id, fixture('csv_tc04_preco_com_taxas.csv'))
  const feesCheckbox = page.getByLabel('Les frais sont déjà inclus dans le montant')
  await feesCheckbox.check()
  await expect(feesCheckbox).toBeChecked()
  await registrar(page, 'e2e_07_tc04_checkbox_taxas_embutidas')

  const importRes = await confirmImportAndWait(page, account.id)
  const sentPayload = importRes.request().postDataJSON()
  expect(sentPayload.feesIncludedInAmount).toBe(true)
  expect(await importRes.json()).toMatchObject({ imported: 2, skipped: 0 })

  const txs = await fetchTransactions(page, account.id)
  expect(txs).toHaveLength(2)
  const buy = txs.find((t) => t.ticker === 'AAPL')!
  const sell = txs.find((t) => t.ticker === 'MSFT')!
  expect(buy.pricePerUnit).toBe(10)
  expect(buy.amount).toBe(-105)
  expect(sell.pricePerUnit).toBe(10)
  expect(sell.amount).toBe(95)
})

/**
 * E2E-05 (TC-05 | RF-05):
 * Herança da moeda nativa da conta (EUR) quando a coluna Currency do CSV está vazia/em branco.
 */
test('E2E-05 (TC-05): herda moeda da conta (EUR) quando coluna Currency está vazia', async ({ page }) => {
  const account = await createAccount(page, 'E2E PEA TC05', 'PEA')
  await openImportModal(page, account.id)

  await uploadCsvAndWaitForPreview(page, account.id, fixture('csv_tc05_moeda_heranca.csv'))
  const importRes = await confirmImportAndWait(page, account.id)
  expect(await importRes.json()).toMatchObject({ imported: 2, skipped: 0 })
  await expect(page.getByText('2 transactions importées')).toBeVisible()
  await registrar(page, 'e2e_08_tc05_moeda_herdada')

  const txs = await fetchTransactions(page, account.id)
  expect(txs).toHaveLength(2)
  expect(txs.every((t) => t.nativeCurrency === 'EUR')).toBe(true)
})

/**
 * E2E-06 (RF-01 — Elegibilidade de conta):
 * A importação CSV é exclusiva para contas de investimento (PEA, CTO, CRYPTO);
 * uma conta corrente (CHECKING) não deve exibir o botão "Importer CSV" na interface.
 */
test('E2E-06 (RF-01): conta corrente (CHECKING) não exibe o botão Importer CSV', async ({ page }) => {
  const checking = await createAccount(page, 'E2E Conta Corrente', 'CHECKING')

  await page.goto(`/accounts/${checking.id}`)
  await expect(page.getByText('E2E Conta Corrente').first()).toBeVisible()
  await expect(page.getByRole('button', { name: 'Importer CSV' })).toHaveCount(0)
  await registrar(page, 'e2e_09_conta_checking_sem_import_csv')
})
