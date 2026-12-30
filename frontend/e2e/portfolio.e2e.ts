import { expect, test, type APIRequestContext, type Page, type TestInfo } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'

async function write(request: APIRequestContext, path: string, method: 'POST' | 'PUT', data: unknown) {
  const csrf = (await (await request.get('/api/auth/csrf')).json()).data
  return request.fetch(path, { method, headers: { [csrf.headerName]: csrf.token }, data })
}

async function signIn(page: Page, username = 'advisor1') {
  await page.goto('/login')
  await page.getByLabel('用户名').fill(username)
  await page.getByLabel('密码', { exact: true }).fill('PortfolioDemo26!')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()
}

async function clickPortfolioNav(page: Page) {
  const trigger = page.getByRole('button', { name: '导航', exact: true })
  if (await trigger.isVisible()) await trigger.click()
  await page.getByRole('navigation', { name: '业务导航' }).getByRole('link', { name: '基金配置', exact: true }).click()
}

async function evidence(page: Page, info: TestInfo, name: string) {
  if (process.env.PW_SCREENSHOT_DIR && info.project.name.endsWith('no-preference')) {
    await mkdir(process.env.PW_SCREENSHOT_DIR, { recursive: true })
    await page.screenshot({ path: join(process.env.PW_SCREENSHOT_DIR, `${name}-${info.project.name}.png`), fullPage: true })
  }
}

async function confirmAction(page: Page, action: () => Promise<unknown>, accept = true) {
  // Route guards await session restoration before opening confirm. Wait for the
  // actual dialog to be handled, including when reduced motion removes UI delays.
  const handled = page.waitForEvent('dialog').then(dialog => accept ? dialog.accept() : dialog.dismiss())
  await Promise.all([action(), handled])
}

test('fund selection, exact cash, save/refresh, validation and stale-save recovery', async ({ page, context }, info) => {
  const failures: string[] = []
  page.on('pageerror', error => failures.push(error.message))
  await page.goto('/login')
  await page.getByLabel('用户名').fill('advisor1')
  await page.getByLabel('密码', { exact: true }).fill('PortfolioDemo26!')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()

  const created = await write(context.request, '/api/products', 'POST', {
    name: `配置验收${Date.now().toString().slice(-8)}`, riskLevel: 'R3', strategyCode: 'BALANCED', featureCode: 'BALANCED',
  })
  expect(created.status()).toBe(200)
  const { id } = (await created.json()).data
  await page.goto(`/advisor/portfolio?productId=${id}`)
  await expect(page.getByRole('heading', { name: '基金配置', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '添加 远山宽基指数' })).toBeEnabled()
  await page.getByLabel('基金代码或名称').fill('010201')
  await expect(page.getByRole('button', { name: /^添加 / })).toHaveCount(1)
  await page.getByRole('button', { name: '添加 远山宽基指数' }).click()
  await page.getByLabel('远山宽基指数目标比例').fill('15')
  await page.getByLabel('基金代码或名称').fill('')
  await page.getByRole('button', { name: '添加 星河红利指数' }).click()
  await page.getByLabel('星河红利指数目标比例').fill('15')
  await page.getByRole('button', { name: '添加 澄海利率债指数' }).click()
  await page.getByLabel('澄海利率债指数目标比例').fill('15')
  await expect(page.getByTestId('cash-weight')).toHaveText('55.00%')
  await expect(page.getByRole('button', { name: '添加 远山宽基指数' })).toBeDisabled()
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.getByRole('status')).toContainText('配置已保存')
  await page.reload()
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('15.00')
  await expect(page.getByTestId('cash-weight')).toHaveText('55.00%')
  await clickPortfolioNav(page)
  await expect(page).toHaveURL(/\/advisor\/portfolio\?productId=/)
  await expect(page.locator('.allocation-editor')).toBeVisible()
  await expect(page.getByRole('heading', { name: '先创建一份产品草稿' })).toHaveCount(0)
  await page.goto(`/advisor/portfolio?productId=${id}`)
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('15.00')
  await page.getByLabel('远山宽基指数目标比例').fill('16')
  await confirmAction(page, () => clickPortfolioNav(page), false)
  await expect(page).toHaveURL(new RegExp(`/advisor/portfolio\\?productId=${id}`))
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('16')
  await evidence(page, info, 'navigation-cancel-keeps-input')
  await confirmAction(page, () => clickPortfolioNav(page))
  await expect(page).toHaveURL(/\/advisor\/portfolio\?productId=/)
  await expect(page.locator('.allocation-editor')).toBeVisible()
  await expect(page.getByRole('heading', { name: '先创建一份产品草稿' })).toHaveCount(0)
  await evidence(page, info, 'navigation-reclick')
  await page.goto(`/advisor/portfolio?productId=${id}`)
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('15.00')
  await page.getByRole('button', { name: '校验送审条件' }).click()
  await expect(page.getByRole('status')).toContainText('配置校验通过')

  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true)
  if (process.env.PW_SCREENSHOT_DIR && info.project.name.endsWith('no-preference')) {
    await mkdir(process.env.PW_SCREENSHOT_DIR, { recursive: true })
    await page.screenshot({ path: join(process.env.PW_SCREENSHOT_DIR, `portfolio-${info.project.name}.png`), fullPage: true })
  }
  await page.getByLabel('远山宽基指数目标比例').fill('80')
  await expect(page.getByRole('alert')).toContainText('合计不得超过 100%')
  await expect(page.getByRole('button', { name: '保存配置', exact: true })).toBeDisabled()
  await page.getByLabel('远山宽基指数目标比例').fill('1.001')
  await expect(page.getByRole('alert')).toContainText('最多两位小数')
  await page.getByLabel('远山宽基指数目标比例').fill('0')
  await expect(page.getByRole('alert')).toContainText('大于 0%')
  await confirmAction(page, () => page.locator('.portfolio-heading').getByRole('link', { name: '产品草稿' }).click(), false)
  await expect(page).toHaveURL(new RegExp(`/advisor/portfolio\\?productId=${id}`))
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('0')
  await confirmAction(page, () => page.getByRole('button', { name: '重新加载' }).click())
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('15.00')

  const otherSave = await write(context.request, `/api/portfolio/products/${id}`, 'PUT', {
    version: 2, funds: [{ code: '010201', weight: '25' }], concentrationNote: '',
  })
  expect(otherSave.status()).toBe(200)
  await page.getByLabel('远山宽基指数目标比例').fill('16')
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.getByRole('alert').first()).toContainText('版本已变更')
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('16')
  await expect(page.getByRole('button', { name: '保存配置', exact: true })).toBeDisabled()
  await confirmAction(page, () => page.getByRole('button', { name: '重新加载' }).click())
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('25.00')
  await expect(page.getByTestId('cash-weight')).toHaveText('75.00%')

  await confirmAction(page, () => page.getByRole('button', { name: '重置本步' }).click())
  await expect(page.getByTestId('cash-weight')).toHaveText('100.00%')
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.getByRole('status')).toContainText('配置已保存')
  await page.getByRole('button', { name: '校验送审条件' }).click()
  await expect(page.getByRole('alert')).toContainText('基金数量须在')
  await expect(page.getByRole('button', { name: '删除 远山宽基指数' })).toHaveCount(0)
  expect(failures).toEqual([])
})

test('lock and special-opening details are visible and excess or incomplete funds are rejected', async ({ page, context }, info) => {
  test.skip(process.env.PW_PORTFOLIO_FIXTURES !== '1', 'Requires isolated demo database seeded with portfolio-browser-fixture.sql')
  const failures: string[] = []
  page.on('pageerror', error => failures.push(error.message))
  await signIn(page)
  const id = 'a3333333-3333-4333-8333-333333333330'
  await page.goto(`/advisor/portfolio?productId=${id}`)
  for (const prefix of ['pool', 'selected']) {
    await expect(page.getByTestId(`${prefix}-opening-099998`)).toContainText('锁定期：30 天')
    await expect(page.getByTestId(`${prefix}-opening-099998`)).toContainText('每月首个交易日开放')
    await expect(page.getByTestId(`${prefix}-opening-099998`)).toContainText('锁定期间无法赎回')
    await expect(page.getByTestId(`${prefix}-opening-099996`)).toContainText('每季度首个交易日开放')
    await expect(page.getByTestId(`${prefix}-opening-099996`)).toContainText('非开放期无法赎回')
  }
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true)
  await evidence(page, info, 'lock-and-opening')
  const before = (await (await context.request.get(`/api/portfolio/products/${id}`)).json()).data
  for (const code of ['099997', '099999']) {
    await page.getByLabel('基金代码或名称').fill(code)
    await expect(page.getByText('没有匹配的可选基金', { exact: false })).toBeVisible()
    expect((await (await context.request.get(`/api/portfolio/products/${id}/funds?q=${code}`)).json()).data).toEqual([])
    const body = { version: before.version, funds: [{ code, weight: '15' }], concentrationNote: '' }
    const save = await write(context.request, `/api/portfolio/products/${id}`, 'PUT', body)
    expect(save.status()).toBe(400)
    expect((await save.json()).data.errors[0].code).toBe('INELIGIBLE_FUND')
    const validation = await write(context.request, `/api/portfolio/products/${id}/validate`, 'POST', body)
    expect((await validation.json()).data.valid).toBe(false)
  }
  expect((await (await context.request.get(`/api/portfolio/products/${id}`)).json()).data).toEqual(before)
  expect(failures).toEqual([])
})

test('read-only products show their status and only an actually empty list asks for a draft', async ({ page }) => {
  test.skip(process.env.PW_PORTFOLIO_FIXTURES !== '1', 'Requires isolated demo database seeded with portfolio-browser-fixture.sql')
  await signIn(page, 'issue3_readonly')
  await page.goto('/advisor/portfolio')
  await expect(page).toHaveURL(/productId=a3333333-3333-4333-8333-333333333331/)
  await expect(page.getByText('暂无可编辑产品，当前展示已保存配置及产品状态。')).toBeVisible()
  await expect(page.getByLabel('远山宽基指数目标比例')).toBeDisabled()
  await expect(page.getByRole('heading', { name: '先创建一份产品草稿' })).toHaveCount(0)
  await clickPortfolioNav(page)
  await expect(page.locator('.allocation-editor')).toBeVisible()
  await page.getByRole('button', { name: '退出登录', exact: true }).click()
  await expect(page).toHaveURL(/\/login/)
  await signIn(page, 'advisor2')
  await page.goto('/advisor/portfolio')
  await expect(page.getByRole('heading', { name: '先创建一份产品草稿' })).toBeVisible()
  await expect(page.locator('#portfolio-product option')).toHaveCount(1)
})
