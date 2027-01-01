import { expect, test } from '@playwright/test'

test('a new company’s admin gets a link, chooses a password and signs in', async ({ page, browser }) => {
  await page.goto('/login')
  await page.getByLabel('Username').fill('admin')
  await page.getByLabel('Password').fill('browser-test-password')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('link', { name: 'Trades', exact: true })).toBeVisible()

  await page.goto('/companies')
  await page.getByLabel('Code').fill('ACME')
  await page.locator('form').getByLabel(/^Name/).fill('Acme Brokerage')
  await page.getByLabel("Their admin's username").fill('ana')
  await page.getByLabel("Their admin's name").fill('Ana Silva')
  await page.getByLabel("Their admin's email").fill('ana@acme.example')
  await page.getByRole('button', { name: 'Add company' }).click()

  // No mail server here, so the page shows the link to pass on.
  await expect(page.getByText("Email isn't set up on this server. Send this link to ana yourself.")).toBeVisible()
  const link = await page.locator('code').innerText()
  await expect(page.getByText('Invited, hasn’t joined yet')).toBeVisible()

  // Ana opens it in a separate browser.
  const ana = await (await browser.newContext()).newPage()
  await ana.goto(link)
  await expect(ana.getByText('Hello Ana Silva. This is for your account at Acme Brokerage.')).toBeVisible()
  await ana.getByLabel('Password', { exact: false }).first().fill('a-long-test-password')
  await ana.getByLabel('Password again').fill('a-long-test-password')
  await ana.getByRole('button', { name: 'Save and sign in' }).click()
  await expect(ana).toHaveURL(/dashboard/)
  await expect(ana.getByText('Acme Brokerage').first()).toBeVisible()

  // The link worked once.
  const again = await (await browser.newContext()).newPage()
  await again.goto(link)
  await expect(again.getByText('This link has expired or was already used. Ask for a new one.')).toBeVisible()

  await page.reload()
  await expect(page.getByText('Invited, hasn’t joined yet')).toHaveCount(0)
})
