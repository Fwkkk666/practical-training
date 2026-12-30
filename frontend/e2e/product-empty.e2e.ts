import { expect, test } from '@playwright/test'

test('an empty advisor workspace has both actions and no horizontal overflow', async ({ page }) => {
  await page.goto('/advisor/products')
  await page.getByLabel('用户名').fill('advisor2')
  await page.getByLabel('密码', { exact: true }).fill('PortfolioDemo26!')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { level: 1, name: '产品草稿', exact: true })).toBeVisible()
  await expect(page.getByText('还没有产品草稿。')).toBeVisible()
  await expect(page.getByRole('heading', { name: '开始创建产品草稿' })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true)
  await page.getByRole('button', { name: '导入样例' }).click()
  await expect(page.getByRole('button', { name: '导入为草稿' })).toHaveCount(6)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true)
})
