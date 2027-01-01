import { expect, test } from '@playwright/test';

const ADMIN_USER = process.env.E2E_ADMIN_USER || 'admin';
const ADMIN_PASS = process.env.E2E_ADMIN_PASS || 'change_me_admin_pass';

test.describe('Scheduled Report E2E', () => {
  test('create -> live next runs -> run now -> DONE -> filter history (no fixed sleeps)', async ({ page }) => {
    const reportName = `E2E Sales ${Date.now()}`;

    await page.goto('/login');
    await page.getByLabel('Username').fill(ADMIN_USER);
    await page.getByLabel('Password').fill(ADMIN_PASS);
    await page.getByRole('button', { name: /sign in/i }).click();

    await expect(page.getByRole('heading', { name: /reports dashboard/i })).toBeVisible();

    // Navigate to editor and configure report
    await page.getByRole('link', { name: /new report/i }).click();
    await expect(page.getByRole('heading', { name: /new scheduled report/i })).toBeVisible();

    await page.getByLabel('Report Name').fill(reportName);
    await page.getByLabel('Cadence').selectOption('WEEKLY');
    await page.getByLabel('Timezone (IANA)').selectOption('Asia/Kolkata');
    await page.getByLabel('Delivery Mode').selectOption('STORE');

    // Deterministic wait for live backend-calculated next 5 run times
    await expect(page.locator('.next-run-item')).toHaveCount(5);

    await page.getByRole('button', { name: /create report/i }).click();
    await expect(page.getByRole('heading', { name: /reports dashboard/i })).toBeVisible();
    await expect(page.getByText(reportName)).toBeVisible();

    // Run now on the newly created report
    const row = page.locator('tbody tr', { hasText: reportName });
    await row.getByRole('link', { name: /run/i }).click();
    await expect(page.getByRole('heading', { name: /run now/i })).toBeVisible();

    await page.getByRole('button', { name: /trigger run now/i }).click();
    await expect(page.getByText('DONE', { exact: true })).toBeVisible({ timeout: 20_000 });
    await expect(page.getByRole('button', { name: /download csv/i })).toBeVisible();

    // Navigate to history and verify filters deterministically
    await page.getByRole('link', { name: /view in history/i }).click();
    await expect(page.getByRole('heading', { name: /run history/i })).toBeVisible();

    await page.getByLabel('Trigger').selectOption('MANUAL');
    await page.getByLabel('Status').selectOption('DONE');

    await expect(page.locator('tbody tr', { hasText: reportName }).first()).toBeVisible();
  });

  test('history filters handle empty and DLQ tabs cleanly', async ({ page }) => {
    await page.goto('/login');
    await page.getByLabel('Username').fill(ADMIN_USER);
    await page.getByLabel('Password').fill(ADMIN_PASS);
    await page.getByRole('button', { name: /sign in/i }).click();

    await page.getByRole('link', { name: /run history/i }).click();
    await expect(page.getByRole('heading', { name: /run history/i })).toBeVisible();

    // Switch to Dead-Letter Queue tab
    await page.getByRole('button', { name: /dead-letter queue/i }).click();
    await expect(
      page.locator('table, .state-box').first(),
    ).toBeVisible();
  });
});
