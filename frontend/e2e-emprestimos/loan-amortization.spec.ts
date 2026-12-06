import { test, expect, type Page } from '@playwright/test'
import { readFileSync } from 'node:fs'
const en = JSON.parse(readFileSync(new URL('../src/i18n/locales/en.json', import.meta.url), 'utf8'))

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('picsou-locale', 'en'))
  await page.goto('/login')
  if (!process.env.E2E_USERNAME || !process.env.E2E_PASSWORD) {
    throw new Error('Set E2E_USERNAME/E2E_PASSWORD for a disposable real test installation; demo and mocked APIs are forbidden here.')
  }
  await expect(page.locator('html')).toHaveAttribute('lang', 'en')
  await page.getByLabel(en.auth.username, { exact: true }).fill(process.env.E2E_USERNAME)
  await page.getByLabel(en.auth.password, { exact: true }).fill(process.env.E2E_PASSWORD)
  await page.getByRole('button', { name: en.auth.loginButton, exact: true }).click()
  await expect(page).not.toHaveURL(/\/login/)
  const sidebarPrompt = page.getByRole('dialog', { name: en.sidebarStylePrompt.title, exact: true })
  await sidebarPrompt.getByRole('radio', { name: en.settings.sidebarStyleCurrent, exact: true }).click()
  await expect(sidebarPrompt).toBeHidden()
})

async function openManualLoanForm(page: Page, name: string) {
  await page.goto('/accounts')
  await page.getByRole('main').getByRole('button', { name: en.accounts.addAccount, exact: true }).first().click()
  const chooser = page.getByRole('dialog', { name: en.addAccount.title, exact: true })
  const manual = chooser.getByRole('button', { name: new RegExp(`^${en.addAccount.manual}\\b`) })
  await manual.press('Enter')
  const dialog = page.getByRole('dialog', { name: en.addAccount.manual, exact: true })
  await dialog.locator('#name').fill(name)
  await dialog.locator('#type').selectOption('LOAN')
  return dialog
}

async function openPersistedAccount(page: Page, name: string) {
  await page.goto('/accounts')
  await page.getByText(name, { exact: true }).click()
  await expect(page).toHaveURL(/\/accounts\/\d+/)
  return Number(new URL(page.url()).pathname.split('/').at(-1))
}

async function expectLoanSchedule(page: Page, id: number, installment: number) {
  const response = await page.request.get(`/api/accounts/${id}/loan-summary`)
  expect(response.ok()).toBeTruthy()
  const result = await response.json()
  expect(result.schedule.map((payment: { totalPayment: number }) => Number(payment.totalPayment)))
    .toEqual([installment, installment, installment])
  expect(Number(result.summary.totalCost)).toBe(3 * installment)
  expect(Number(result.schedule.at(-1).remainingBalance)).toBe(0)
}

test('E2E-PCV-01 [Paulo] recalculates automatic installments after editing a loan', async ({ page }) => {
  const name = `E2E Loan ${Date.now()}`
  const dialog = await openManualLoanForm(page, name)
  await dialog.locator('#borrowedAmount').fill('1200')
  await dialog.locator('#interestRatePct').fill('0')
  // DateInput uses the en-US month/day/year format for this scenario.
  await dialog.locator('#startDate').fill('01/01/2030')
  await dialog.locator('#endDate').fill('04/01/2030')
  const saveNewLoan = dialog.getByRole('button', { name: en.common.save, exact: true })
  await expect(saveNewLoan).toBeEnabled()
  await saveNewLoan.press('Enter')
  await expect(dialog).not.toBeVisible()
  const id = await openPersistedAccount(page, name)
  await expectLoanSchedule(page, id, 400)

  await page.goto('/accounts')
  const card = page.locator('div.relative.group').filter({ has: page.getByText(name, { exact: true }) })
  await card.hover()
  await card.locator('button').filter({ has: page.locator('svg.lucide-pencil') }).click()
  const editDialog = page.getByRole('dialog', { name: en.accounts.editAccount, exact: true })
  await editDialog.locator('#borrowedAmount').fill('1500')
  const saveEditedLoan = editDialog.getByRole('button', { name: en.common.save, exact: true })
  await expect(saveEditedLoan).toBeEnabled()
  await saveEditedLoan.press('Enter')
  await expect(editDialog).not.toBeVisible()
  expect(await openPersistedAccount(page, name)).toBe(id)
  await expectLoanSchedule(page, id, 500)

  await page.reload()
  await expect(page.getByText(name, { exact: true }).first()).toBeVisible()
  await expectLoanSchedule(page, id, 500)
  await page.screenshot({ path: test.info().outputPath('loan-persisted.png'), fullPage: true })
})
