import { createServer } from 'node:http'
import { expect, test } from '@playwright/test'

test('an admin connects Slack, and sees why the AI is off', async ({ page }) => {
  const received: string[] = []
  const slack = createServer((request, response) => {
    let body = ''
    request.on('data', (chunk) => (body += chunk))
    request.on('end', () => {
      received.push(body)
      response.end('ok')
    })
  })
  await new Promise<void>((resolve) => slack.listen(18092, '127.0.0.1', resolve))

  await page.goto('/login')
  await page.getByLabel('Username').fill('admin')
  await page.getByLabel('Password').fill('browser-test-password')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByRole('button', { name: 'More' }).click()
  await page.getByRole('menuitem', { name: /^Connections/ }).click()

  await expect(page.getByText('AI_CHAT_MODEL')).toBeVisible()
  await page.getByLabel('Webhook address').fill('https://example.com/services/T/B/x')
  await page.getByRole('button', { name: 'Connect Slack' }).click()
  await expect(page.getByRole('alert').getByText('That isn\'t a Slack webhook address.')).toBeVisible()

  await page.getByLabel('Webhook address').fill('http://127.0.0.1:18092/services/T/B/x')
  await page.getByRole('button', { name: 'Connect Slack' }).click()
  await expect(page.getByText('Connected', { exact: true })).toBeVisible()
  expect(received).toHaveLength(1)
  expect(await page.content()).not.toContain('/services/T/B/x')

  await page.getByRole('button', { name: 'Send test' }).click()
  await expect(page.getByText('Test sent. Look in the channel.')).toBeVisible()
  expect(received).toHaveLength(2)

  page.on('dialog', (dialog) => void dialog.accept())
  await page.getByRole('button', { name: 'Disconnect' }).click()
  await expect(page.getByText('Not connected')).toBeVisible()
  await new Promise((resolve) => slack.close(resolve))
})

test('someone who forgot their password asks for a link', async ({ page }) => {
  await page.goto('/login')
  await page.getByRole('link', { name: 'Forgot password?' }).click()
  // Both pages have a Username box: wait for the new page, or a slow browser fills in the old one.
  await expect(page.getByRole('heading', { name: 'Forgot your password?' })).toBeVisible()
  await page.getByLabel('Username').fill('whoever')
  await page.getByRole('button', { name: 'Send me a link' }).click()
  await expect(page.getByText(/a link to choose a new password is on its way/)).toBeVisible()
})
