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
  await page.reload()
  await expect(page.getByRole('heading', { name: /远山均衡优选/ })).toBeVisible()
  await expect(curve).toBeVisible()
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
  await page.getByRole('button', { name: /模拟签约/ }).click()
  await expect(page).toHaveURL(/orders\?productId=p1&version=2$/)
  await page.goBack()
  await expect(curve).toBeVisible()
  if (compact) await page.getByRole('button', { name: /返回产品列表/ }).click()
  await page.getByRole('button', { name: '下一页' }).click()
  await products.filter({ hasText: '远山稳健新选' }).click()
  await expect(page.getByText('暂无估值', { exact: true })).toBeVisible()
  await page.goto('/market?id=draft')
  await expect(page.getByRole('alert')).toContainText('暂未开放')
  await expect(page.getByRole('button', { name: /模拟签约/ })).toHaveCount(0)
  expect(failures).toEqual([])
})

test('同一产品对第二个客户隐藏第一位客户的报告', async ({ page }) => {
  await page.goto('/market?id=p1')
  await login(page, 'customer2')
  await page.getByRole('button', { name: '我的持仓报告' }).click()
  await expect(page.getByText('暂无可披露的本人持仓报告')).toBeVisible()
  await expect(page.getByText('26.30%')).toHaveCount(0)
})

test('签约前版本变化或停售时阻止跳转并移除旧内容（模拟回包）', async ({ page }) => {
  await page.goto('/market?id=p1')
  await login(page, 'customer1')
  const action = page.getByRole('button', { name: /模拟签约/ })
  const curve = page.getByTestId('product-curve')
  await expect(curve).toBeVisible()
  const path = '**/api/market/p1?period=*'
  await page.route(path, async route => {
    const response = await route.fetch()
    const json = await response.json()
    json.data.product.version++
    await route.fulfill({ response, json })
  }, { times: 1 })
  await action.click()
  await expect(page.getByRole('alert')).toContainText('版本已更新')
  await expect(page).toHaveURL(/market\?id=p1$/)
  await expect(curve).toHaveCount(0)
  await expect(action).toHaveCount(0)
  await page.getByRole('button', { name: '重试' }).click()
  await expect(curve).toBeVisible()
  await page.route('**/api/market?**', route => route.fulfill({
    json: { code: 'OK', data: { items: [], total: 0, page: 1, size: 5 } },
  }))
  await page.route(path, route => route.fulfill({ status: 404, json: { code: 'NOT_FOUND' } }))
  await action.click()
  await expect(page.getByRole('alert')).toContainText('产品不存在或暂未开放')
  await expect(page).toHaveURL(/market\?id=p1$/)
  await expect(curve).toHaveCount(0)
  await expect(action).toHaveCount(0)
  await expect(page.locator('.detail h2')).toHaveCount(0)
  await expect(page.locator('.market h1 small')).toHaveText('0 只')
  await expect(page.locator('.market .item')).toHaveCount(0)
})

test('切换产品、区间和筛选时中止旧请求，迟到的复核不能触发跳转', async ({ page }, info) => {
  test.skip(info.project.name !== '1440-no-preference', '桌面同时显示列表与详情')
  await page.goto('/market?id=p1')
  await login(page, 'customer1')
  const action = page.getByRole('button', { name: /模拟签约/ })
  const items = page.locator('.market .item')
  await expect(action).toBeVisible()
  await expect(items).toHaveCount(5)

  async function interrupt(pattern: string, start: () => Promise<void>, change: () => Promise<void>) {
    let release!: () => void
    const waiting = new Promise<void>(resolve => { release = resolve })
    let received!: () => void
    const pending = new Promise<void>(resolve => { received = resolve })
    await page.route(pattern, async route => {
      const response = await route.fetch()
      received()
      await waiting
      await route.fulfill({ response })
    }, { times: 1 })
    try {
      const request = page.waitForRequest(pattern)
      await start()
      const old = await request
      await pending
      const stopped = page.waitForEvent('requestfailed', r => r === old)
      await change()
      await stopped
    } finally {
      release()
    }
  }

  await interrupt('**/api/market/p1?period=3m', () => action.click(), () => items.nth(1).click())
  await expect(page.locator('.detail h2')).toContainText('清泉短债组合')
  await interrupt('**/api/market/p2?period=1m',
    () => page.getByRole('button', { name: '近1月' }).click(), () => items.first().click())
  await expect(page.locator('.detail h2')).toContainText('远山均衡优选')
  await expect(page.getByRole('button', { name: '近3月' })).toHaveAttribute('aria-pressed', 'true')
  const risk = page.getByLabel('风险等级')
  await interrupt('**/api/market?*risk=R3*', async () => { await risk.selectOption('R3') },
    async () => { await risk.selectOption('R2') })
  await expect(items).toHaveCount(2)
  await expect(page.locator('.detail h2')).toContainText('清泉短债组合')
  await expect(page).toHaveURL(/\/market$/)
})
