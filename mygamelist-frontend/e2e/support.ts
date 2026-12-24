import { expect, type Page } from '@playwright/test';

export const api = 'http://127.0.0.1:18141';
export const ui = 'http://127.0.0.1:4214';

export async function login(page: Page, email = 'alice@example.test', password = 'Example414!') {
  await page.goto('/login');
  await page.locator('#email').fill(email);
  await page.locator('#password').fill(password);
  await page.locator('.btn-submit').click();
  await expect(page).toHaveURL('/home');
  await expect(page.locator('.btn-logout')).toBeVisible();
}

export async function logout(page: Page) {
  await page.locator('.btn-logout').click();
  await expect(page).toHaveURL('/landing');
  expect(await page.evaluate(() => localStorage.getItem('token'))).toBeNull();
}
