import { expect, test, type APIRequestContext } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'

async function write(request: APIRequestContext, path: string, method: 'POST' | 'PUT', data: unknown) {
  const csrf = (await (await request.get('/api/auth/csrf')).json()).data
  return request.fetch(path, { method, headers: { [csrf.headerName]: csrf.token }, data })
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
  page.once('dialog', dialog => dialog.dismiss())
  await page.locator('.portfolio-heading').getByRole('link', { name: '产品草稿' }).click()
  await expect(page).toHaveURL(new RegExp(`/advisor/portfolio\\?productId=${id}`))
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('0')
  page.once('dialog', dialog => dialog.accept())
  await page.getByRole('button', { name: '重新加载' }).click()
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
  page.once('dialog', dialog => dialog.accept())
  await page.getByRole('button', { name: '重新加载' }).click()
  await expect(page.getByLabel('远山宽基指数目标比例')).toHaveValue('25.00')
  await expect(page.getByTestId('cash-weight')).toHaveText('75.00%')

  page.once('dialog', dialog => dialog.accept())
  await page.getByRole('button', { name: '重置本步' }).click()
  await expect(page.getByTestId('cash-weight')).toHaveText('100.00%')
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.getByRole('status')).toContainText('配置已保存')
  await page.getByRole('button', { name: '校验送审条件' }).click()
  await expect(page.getByRole('alert')).toContainText('基金数量须在')
  await expect(page.getByRole('button', { name: '删除 远山宽基指数' })).toHaveCount(0)
  expect(failures).toEqual([])
})
