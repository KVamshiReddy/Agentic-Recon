import { expect, test, type Page } from '@playwright/test'

async function addTrade(page: Page, fillId: string, shares: string) {
  await page.getByLabel('Symbol', { exact: true }).fill('AAPL')
  await page.getByLabel('Shares', { exact: true }).fill(shares)
  await page.getByLabel('Price', { exact: true }).fill('189.45')
  await page.getByLabel('Client account').fill('user_1')
  await page.getByLabel('Fill ID').fill(fillId)
  await page.getByRole('button', { name: 'Add trade', exact: true }).click()
  await expect(page.getByText(`${fillId} added`)).toBeVisible()
}

test('a duplicate trade is found, noted, fixed and approved', async ({ page }) => {
  await page.goto('/login')
  await page.getByLabel('Username').fill('admin')
  await page.getByLabel('Password').fill('browser-test-password')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByText('No trades recorded for this date yet.')).toBeVisible()

  // The same trade, booked twice.
  await page.getByRole('link', { name: 'Trades', exact: true }).click()
  await page.getByRole('button', { name: 'Add a trade' }).click()
  await addTrade(page, 'F-1', '0.26392188')
  await addTrade(page, 'F-2', '0.26392188')

  // The clearing house settled one of them.
  await page.getByRole('link', { name: 'Settlement', exact: true }).click()
  await page.locator('input[type=file]').setInputFiles({
    name: 'settlement.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from('symbol,settled_shares\nAAPL,0.26\n'),
  })
  await page.getByRole('button', { name: /^Load/ }).click()
  await expect(page.getByText('Uploaded 1 settlement records')).toBeVisible()

  await page.getByRole('link', { name: 'Dashboard' }).click()
  await page.getByRole('button', { name: 'Run reconciliation' }).click()
  await expect(page.getByRole('heading', { name: '1 break needs your attention.' })).toBeVisible()
  await page.getByRole('button', { name: 'Review breaks' }).click()
  await page.getByRole('cell', { name: 'AAPL' }).click()

  // The AI is off here: its button stays visible and says why.
  const panel = page.getByRole('dialog')
  await expect(panel.getByRole('button', { name: 'Ask the AI' })).toBeDisabled()
  await expect(panel.getByText('AI isn\'t set up on this server.')).toBeVisible()

  // A note leaves the status as it is.
  await panel.getByRole('button', { name: 'Add a note' }).click()
  await panel.getByRole('textbox').fill('Looks booked twice')
  await panel.getByRole('button', { name: 'Save note' }).click()
  await panel.getByText(/^History/).click()
  await expect(panel.getByText('Looks booked twice')).toBeVisible()
  await expect(panel.getByText('Escalated', { exact: true }).first()).toBeVisible()

  await expect(panel.getByText('Cancel fill F-2', { exact: true })).toBeVisible()
  await panel.getByRole('button', { name: 'Approve fix' }).click()
  await panel.getByRole('button', { name: 'Yes, make this change' }).click()
  await expect(panel.getByRole('heading', { name: 'Fixed. AAPL now matches to rounding.' })).toBeVisible()
  await expect(panel.getByText('+0.26784376')).toBeVisible()
  await expect(panel.getByText('+0.00392188')).toBeVisible()
  await panel.getByRole('button', { name: 'Back to breaks' }).click()

  await page.getByRole('link', { name: 'Dashboard' }).click()
  await expect(page.getByRole('heading', { name: 'All clear.' })).toBeVisible()

  // A late trade: the results are out of date, and the dashboard says so.
  await page.getByRole('link', { name: 'Trades', exact: true }).click()
  await page.getByRole('button', { name: 'Add a trade' }).click()
  await addTrade(page, 'F-3', '50')
  await page.getByRole('link', { name: 'Dashboard' }).click()
  await expect(page.getByRole('heading', { name: 'The figures changed since the last run.' })).toBeVisible()
  await page.getByRole('button', { name: 'Run again' }).click()
  await expect(page.getByRole('heading', { name: '1 break needs your attention.' })).toBeVisible()
})
