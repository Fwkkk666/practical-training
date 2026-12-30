import { expect, test, type Page, type Route } from '@playwright/test'
import type { SubmitOrderInput } from '../src/features/orders/model'

function product(id: string, version = id === 'A' ? 1 : 2) {
  return { productId: id, productCode: 'CODE-' + id, version, name: '产品' + id, riskLevel: 'R2' }
}

function check(id: string, result = 'MATCH', code = id) {
  const item = product(id)
  return {
    ...item, productName: item.name, productRiskLevel: 'R2', customerRiskLevel: 'R2',
    otcEnabled: true, riskProfileValid: true, riskMatched: true, termMatched: true,
    typesMatched: result !== 'WARNING', eligible: result !== 'BLOCKED', suitabilityResult: result,
    differences: result === 'WARNING' ? ['投资类型存在差异'] : [],
    blockingReasons: result === 'BLOCKED' ? ['资格受限'] : [],
    requiredConfirmations: (result === 'WARNING' ? [code, 'WARN'] : [code]).map(key =>
      ({ code: key, title: '确认书' + key, content: '条款' + key })),
  }
}

async function setup(page: Page, query = '') {
  const token = (await (await page.request.get('/api/auth/csrf')).json()).data
  const login = await page.request.post('/api/auth/login', {
    headers: { [token.headerName]: token.token }, data: { username: 'customer1', password: 'PortfolioDemo26!' },
  })
  expect(login.ok()).toBeTruthy()
  const products = [product('A'), product('B')]
  const records: unknown[] = []
  const checks: Route[] = []
  const posts: Route[] = []
  await page.route('**/api/orders**', async route => {
    const request = route.request()
    const path = new URL(request.url()).pathname
    if (request.method() === 'POST') posts.push(route)
    else if (path.endsWith('/suitability-checks')) checks.push(route)
    else await route.fulfill({ json: { code: 'OK', data: path.endsWith('/products') ? products : records } })
  })
  await page.goto('/orders' + query)
  const card = (id: string) => page.locator('.product-card').filter({ hasText: 'CODE-' + id })
  async function select(id: string) {
    const index = checks.length
    await card(id).click()
    await expect.poll(() => checks.length).toBe(index + 1)
    return checks[index]!
  }
  async function reply(route: Route, data: unknown, status = 200) {
    const finished = page.waitForEvent('requestfinished', req => req === route.request())
    await route.fulfill({ status, json: { code: status === 200 ? 'OK' : 'ERROR', data, message: '旧预检失败' } })
    await finished
    await page.evaluate(() => new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve()))))
  }
  const bodies = () => posts.map(route => route.request().postDataJSON() as SubmitOrderInput)
  return { records, products, checks, posts, bodies, card, select, reply, submit: page.locator('button[type=submit]'),
    summary: page.locator('.selected-summary'), badge: page.locator('.result-badge') }
}

test('迟到的 A 不能替换 B 的确认书和提交对象', async ({ page }) => {
  const ui = await setup(page)
  const first = await ui.select('A')
  await ui.reply(await ui.select('B'), check('B'))
  await expect(ui.badge).toHaveText('风险等级匹配')
  await ui.reply(first, check('A'))
  await expect(ui.card('B')).toHaveAttribute('aria-pressed', 'true')
  await expect(ui.summary).toContainText('产品B')
  await expect(ui.summary).toContainText('CODE-B · v2')
  await expect(page.locator('input[type=checkbox]').first()).toHaveId('confirm-B')
  await page.locator('input[type=checkbox]').first().check()
  await ui.submit.click()
  await expect.poll(() => ui.posts.length).toBe(1)
  expect(ui.bodies()).toEqual([expect.objectContaining({ productId: 'B', version: 2, confirmedCodes: ['B'] })])
})

test('旧请求失败不会打断当前预检', async ({ page }) => {
  const ui = await setup(page)
  const first = await ui.select('A')
  const second = await ui.select('B')
  await ui.reply(first, null, 409)
  await expect(page.getByText('正在检查适当性…')).toBeVisible()
  await expect(page.locator('.order-error')).toHaveCount(0)
  await expect(ui.submit).toHaveCount(0)
  await ui.reply(second, check('B'))
  await expect(ui.badge).toHaveText('风险等级匹配')
  await expect(page.locator('.order-error')).toHaveCount(0)
})

test('A→B→A 仅保留第二次 A 的预检', async ({ page }) => {
  const ui = await setup(page)
  const first = await ui.select('A')
  await ui.reply(await ui.select('B'), check('B', 'MATCH', 'COMMON'))
  await page.locator('#confirm-COMMON').check()
  await ui.reply(await ui.select('A'), check('A', 'MATCH', 'COMMON'))
  await expect(page.locator('#confirm-COMMON')).not.toBeChecked()
  await ui.reply(first, check('A', 'WARNING', 'OLD'))
  await expect(ui.badge).toHaveText('风险等级匹配')
  await expect(page.locator('#confirm-COMMON')).not.toBeChecked()
  await expect(page.locator('#confirm-OLD')).toHaveCount(0)
  await expect(ui.submit).toBeDisabled()
})

for (const change of ['版本变化', '停售']) {
  test('专区进入后刷新发现' + change, async ({ page }) => {
    const ui = await setup(page, '?productId=A&version=1')
    await expect.poll(() => ui.checks.length).toBe(1)
    const query = new URL(ui.checks[0].request().url()).searchParams
    expect(Object.fromEntries(query)).toMatchObject({ productId: 'A', version: '1' })
    await ui.reply(ui.checks[0], check('A'))
    await page.locator('#confirm-A').check()
    await expect(ui.submit).toBeEnabled()
    if (change === '停售') ui.products.shift()
    else ui.products[0] = product('A', 3)
    await page.locator('.orders-head button').click()
    await expect(page.locator('.order-error')).toContainText('重新选择')
    await expect(ui.summary).toHaveCount(0)
    await expect(ui.submit).toHaveCount(0)
    await expect(page.locator('#confirm-A')).toHaveCount(0)
    expect(ui.checks).toHaveLength(1)
    expect(ui.posts).toHaveLength(0)
  })
}

test('过期专区链接及错配预检均不可签约', async ({ page }) => {
  const ui = await setup(page, '?productId=A&version=3')
  await expect(page.locator('.order-error')).toContainText('重新选择')
  expect(ui.checks).toHaveLength(0)
  await ui.reply(await ui.select('A'), check('A'))
  await page.locator('#confirm-A').check()
  for (const mismatch of [check('B'), { ...check('A'), version: 3 }]) {
    await ui.reply(await ui.select('A'), mismatch)
    await expect(page.locator('.order-error')).toContainText('不符')
    await expect(page.locator('.confirmation-form')).toHaveCount(0)
    await expect(ui.summary).toContainText('CODE-A · v1')
  }
  expect(ui.posts).toHaveLength(0)
})

test('警示须完整确认，阻断禁止提交', async ({ page }) => {
  const ui = await setup(page)
  await ui.reply(await ui.select('A'), check('A', 'WARNING'))
  await expect(ui.badge).toHaveText('存在差异，需确认')
  await expect(ui.badge).toHaveClass(/warning/)
  await expect(page.getByText('投资类型存在差异')).toBeVisible()
  await page.locator('#confirm-A').check()
  await expect(ui.submit).toBeDisabled()
  await page.locator('form.confirmation-form').dispatchEvent('submit')
  await page.locator('#confirm-WARN').check()
  await expect(ui.submit).toBeEnabled()
  await ui.reply(await ui.select('B'), check('B', 'BLOCKED'))
  await expect(ui.badge).toHaveText('暂不可签约')
  await expect(page.getByText('资格受限')).toBeVisible()
  await page.locator('#confirm-B').check()
  await expect(ui.submit).toBeDisabled()
  await page.locator('form.confirmation-form').dispatchEvent('submit')
  expect(ui.posts).toHaveLength(0)
})

test('提交期间锁定选择和刷新，断网重试复用幂等键，成功后禁止重复签约', async ({ page }) => {
  const ui = await setup(page)
  await ui.reply(await ui.select('B'), check('B'))
  const link = page.getByRole('link', { name: '《确认书B》' })
  await link.click()
  await expect(page.getByRole('dialog')).toContainText('条款B')
  await page.getByRole('button', { name: '关闭' }).click()
  await expect(page.locator('#confirm-B')).not.toBeChecked()
  await page.locator('#confirm-B').check()
  await ui.submit.click()
  await expect.poll(() => ui.posts.length).toBe(1)
  const refresh = page.locator('.orders-head button')
  for (const control of [ui.submit, ui.card('A'), refresh]) {
    await expect(control).toBeDisabled()
    await control.dispatchEvent('click')
  }
  await page.locator('.confirmation-form').dispatchEvent('submit')
  await expect(ui.summary).toContainText('产品B')
  expect(ui.checks).toHaveLength(1)
  expect(ui.posts).toHaveLength(1)
  await ui.posts[0].abort('failed')
  await expect(ui.submit).toBeEnabled()
  await ui.submit.click()
  await expect.poll(() => ui.posts.length).toBe(2)
  const [first, retry] = ui.bodies()
  expect(first).toMatchObject({ productId: 'B', version: 2, idempotencyKey: expect.any(String) })
  expect(retry).toEqual(first)
  const receipt = { id: 'receipt-b', ...product('B'), productName: '产品B', receiptCode: 'REC-B', confirmations: [],
    createdAt: '2026-12-30T09:00:00Z', status: 'ACCEPTED', suitabilityResult: 'MATCH' }
  ui.records.push(receipt)
  await ui.reply(ui.posts[1], receipt)
  await expect(page.locator('.success-box')).toContainText('REC-B')
  await expect(ui.submit).toHaveCount(0)
  await expect(page.locator('.confirmation-form')).toHaveCount(0)
  await ui.reply(await ui.select('A'), check('A'))
  await expect(page.locator('.success-box')).toHaveCount(0)
  await ui.reply(await ui.select('B'), check('B'))
  await expect(page.locator('.signed-note')).toBeVisible()
  await expect(ui.submit).toHaveCount(0)
  await expect(page.locator('.confirmation-form')).toHaveCount(0)
  expect(ui.posts).toHaveLength(2)
  await page.getByRole('link', { name: '查看签约记录' }).click()
  await expect(page.locator('.record-card.highlighted')).toContainText('REC-B')
  await expect(page.getByRole('heading', { name: '我的签约记录' })).toBeVisible()
})
