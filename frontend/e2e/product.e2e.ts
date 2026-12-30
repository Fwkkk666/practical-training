import { expect, test, type Page } from '@playwright/test'

async function checkWidth(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true)
}

async function openDraft(page: Page, code: string) {
  await page.goto('/advisor/products')
  const item = page.locator('.product-list-item').filter({ hasText: code })
  await expect(item).toBeEnabled()
  await item.click()
  await expect(item).toHaveAttribute('aria-pressed', 'true')
  await expect(page.locator('.product-panel-head')).toContainText(code)
}

test('draft refresh, two-tab conflict, failed reload, manual retry and import', async ({ page, context }) => {
  await page.goto('/advisor/products')
  await page.getByLabel('用户名').fill('advisor1')
  await page.getByLabel('密码', { exact: true }).fill('PortfolioDemo26!')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  const create = page.locator('.product-heading-actions').getByRole('button', { name: '新建草稿' })
  await create.click()
  const name = page.getByLabel('产品名称')
  const save = page.getByRole('button', { name: '保存草稿' })
  await expect(name).toBeFocused()
  await name.fill('组合草稿甲乙测试')
  const creation = page.waitForResponse(r => r.url().endsWith('/api/products') && r.request().method() === 'POST')
  await save.click()
  const { id, code, version } = (await (await creation).json()).data
  expect(version).toBe(1)
  await expect(page.locator('.product-version')).toContainText(id)
  await expect(page.getByRole('heading', { name: '送审材料' })).toBeVisible()
  await expect(page.locator('.product-config a')).toHaveAttribute('href', '/advisor/portfolio?productId=' + id)
  await checkWidth(page)
  await openDraft(page, code)
  await expect(name).toHaveValue('组合草稿甲乙测试')
  const other = await context.newPage()
  await openDraft(other, code)
  const otherName = other.getByLabel('产品名称')
  await otherName.fill('乙方未保存修改')
  await name.fill('甲方已保存修改')
  await save.click()
  await expect(page.locator('.product-version')).toContainText('版本：2')
  await openDraft(page, code)
  await expect(name).toHaveValue('甲方已保存修改')
  await expect(page.locator('.product-version')).toContainText(id)
  await expect(page.locator('.product-list-item.active')).toContainText('v2')

  const otherSave = other.getByRole('button', { name: '保存草稿' })
  const conflict = other.waitForResponse(r => r.url().endsWith(id) && r.request().method() === 'PUT')
  await otherSave.click()
  expect((await conflict).status()).toBe(409)
  const reload = other.getByRole('button', { name: '重新加载最新版本' })
  await expect(reload).toBeFocused()
  await expect(other.getByRole('alert')).toContainText('requestId')
  await expect(otherName).toHaveValue('乙方未保存修改')
  await checkWidth(other)
  other.once('dialog', dialog => dialog.dismiss())
  await reload.click()
  await expect(otherName).toHaveValue('乙方未保存修改')
  await other.route('**/api/products/' + id, route => route.abort(), { times: 1 })
  other.once('dialog', dialog => dialog.accept())
  await reload.click()
  await expect(other.getByRole('alert')).toContainText('服务暂不可用')
  await expect(otherName).toHaveValue('乙方未保存修改')
  await expect(otherSave).toHaveCount(0)
  other.once('dialog', dialog => dialog.accept())
  await reload.click()
  await expect(otherName).toHaveValue('甲方已保存修改')
  await expect(other.locator('.product-list-item.active')).toContainText('甲方已保存修改')
  await expect(other.locator('.product-version')).toContainText('版本：2')
  await otherName.fill('乙方重新编辑')
  other.once('dialog', dialog => dialog.dismiss())
  await other.getByRole('button', { name: '新建草稿' }).click()
  await expect(otherName).toHaveValue('乙方重新编辑')
  await otherSave.click()
  await expect(other.locator('.product-version')).toContainText('版本：3')
  await expect(other.locator('.product-version')).toContainText(id)
  await other.close()

  await page.getByRole('button', { name: '导入样例' }).click()
  await page.locator('.import-card').filter({ hasText: '长风红利FOF' }).getByRole('button').click()
  await expect(page.locator('.product-panel-head')).toContainText('长风红利FOF')
  await expect(page.locator('.config-cash')).toContainText('5.00%')
  await expect(page.locator('.product-version')).toContainText('版本：1')
  await name.fill('未保存导入修改')
  page.once('dialog', dialog => dialog.dismiss())
  await page.locator('.product-list-item').filter({ hasText: code }).click()
  await expect(name).toHaveValue('未保存导入修改')
  await page.getByRole('button', { name: '恢复', exact: true }).click()
  await expect(name).toHaveValue('长风红利FOF')
  await checkWidth(page)
})

test('a pending detail read does not block navigation', async ({ page, context }) => {
  await page.goto('/login')
  await page.getByLabel('用户名').fill('advisor1')
  await page.getByLabel('密码', { exact: true }).fill('PortfolioDemo26!')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()
  const csrf = (await (await context.request.get('/api/auth/csrf')).json()).data
  const created = await context.request.post('/api/products', {
    headers: { [csrf.headerName]: csrf.token },
    data: { name: '快速导航测试', riskLevel: 'R3', strategyCode: 'BALANCED', featureCode: 'BALANCED' },
  })
  expect(created.status()).toBe(200)
  let release!: () => void
  const gate = new Promise<void>(resolve => { release = resolve })
  const detail = /\/api\/products\/[a-f0-9-]{36}$/
  await page.route(detail, async route => {
    await gate
    await route.continue()
  })
  const pending = page.waitForRequest(detail)
  try {
    await page.goto('/advisor/products')
    await pending
    const menu = page.getByRole('button', { name: '导航', exact: true })
    if (await menu.isVisible()) await menu.click()
    const nav = page.getByRole('navigation', { name: '业务导航' })
    await nav.getByRole('link', { name: '基金配置' }).click()
    await expect(page).toHaveURL(/\/advisor\/portfolio(?:\?|$)/)
  } finally {
    release()
    await page.unrouteAll({ behavior: 'wait' })
  }
})
