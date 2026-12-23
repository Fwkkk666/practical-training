import { expect, test, type Page } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'

async function login(page: Page, user: string) {
  await page.getByLabel('用户名').fill(user)
  await page.getByLabel('密码', { exact: true }).fill('PortfolioDemo26!')
  await page.getByRole('button', { name: '登录', exact: true }).click()
}

async function fits(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
}

test('客户专区、净值区间、本人报告与订购参数', async ({ page, viewport }, info) => {
  const compact = (viewport?.width ?? 1440) <= 1100
  const failures: string[] = []
  page.on('pageerror', error => failures.push(error.message))
  await page.goto('/market')
  await login(page, 'customer1')
  await expect(page.getByRole('heading', { name: /产品专区/ })).toBeVisible()
  const products = page.locator('.market .item')
  await expect(products).toHaveCount(5)
  await fits(page)
  await page.getByLabel('风险等级').selectOption('R3')
  await expect(products).toHaveCount(2)
  await page.getByLabel('搜索产品名称或代码').fill('远山')
  await expect(products).toHaveCount(1)
  await products.first().click()
  await expect(page).toHaveURL(/market\?id=p1$/)
  const curve = page.getByTestId('product-curve')
  const gain = page.getByTestId('gain')
  await expect(curve).toBeVisible()
  await expect(page.getByRole('cell', { name: '25.00%' })).toBeVisible()
  await fits(page)
  if (process.env.PW_SCREENSHOT_DIR && info.project.name.endsWith('-no-preference')) {
    await mkdir(process.env.PW_SCREENSHOT_DIR, { recursive: true })
    await page.screenshot({ path: join(process.env.PW_SCREENSHOT_DIR, 'market-' + viewport?.width + '.png'),
      fullPage: true, animations: 'disabled' })
  }
  const original = await curve.getAttribute('d')
  const yield3m = await gain.textContent()
  await page.getByRole('button', { name: '近1月' }).click()
  await expect(page.getByRole('button', { name: '近1月' })).toHaveAttribute('aria-pressed', 'true')
  await expect(curve).not.toHaveAttribute('d', original!)
  await expect(gain).not.toHaveText(yield3m!)
  await page.getByRole('button', { name: '近3年' }).click()
  await expect(page.getByText(/区间历史不足/)).toBeVisible()
  await page.getByRole('button', { name: '我的持仓报告' }).click()
  await expect(page.getByRole('cell', { name: '26.30%' })).toBeVisible()
  await page.getByRole('button', { name: '交易规则' }).click()
  await expect(page.getByText('100,000 元', { exact: true })).toBeVisible()
  await page.getByRole('link', { name: /模拟签约/ }).click()
  await expect(page).toHaveURL(/orders\?productId=p1&version=2$/)
  await page.goBack()
  await expect(curve).toBeVisible()
  if (compact) await page.getByRole('button', { name: /返回产品列表/ }).click()
  await page.getByRole('button', { name: '下一页' }).click()
  await products.filter({ hasText: '远山稳健新选' }).click()
  await expect(page.getByText('暂无估值', { exact: true })).toBeVisible()
  await page.goto('/market?id=draft')
  await expect(page.getByRole('alert')).toContainText('暂未开放')
  await expect(page.getByRole('link', { name: /模拟签约/ })).toHaveCount(0)
  expect(failures).toEqual([])
})

test('同一产品对第二个客户隐藏第一位客户的报告', async ({ page }) => {
  await page.goto('/market?id=p1')
  await login(page, 'customer2')
  await page.getByRole('button', { name: '我的持仓报告' }).click()
  await expect(page.getByText('暂无可披露的本人持仓报告')).toBeVisible()
  await expect(page.getByText('26.30%')).toHaveCount(0)
})
