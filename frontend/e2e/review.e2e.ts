import { expect, test, type APIRequestContext, type Page } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'

async function post(request: APIRequestContext, path: string, data?: unknown) {
  const token = (await (await request.get('/api/auth/csrf')).json()).data
  const result = await request.post(path, { headers: { [token.headerName]: token.token }, data })
  expect(result.status(), path).toBe(200)
  return (await result.json()).data
}

async function switchTo(page: Page, username: string, path: string) {
  await post(page.request, '/api/auth/logout')
  await post(page.request, '/api/auth/login', { username, password: 'PortfolioDemo26!' })
  await page.goto(path)
}

async function openReview(page: Page, reviewer: string, code: string) {
  await switchTo(page, reviewer, '/review')
  await page.getByLabel('搜索审核产品').fill(code)
  await page.getByRole('button', { name: new RegExp(code) }).click()
  await expect(page.getByRole('article', { name: '审核详情' })).toContainText(code)
}

async function evidence(page: Page, project: string, stage: string) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true)
  const directory = process.env.PW_SCREENSHOT_DIR
  if (!directory || !project.endsWith('no-preference')) return
  await mkdir(directory, { recursive: true })
  await page.evaluate(() => window.scrollTo(0, 0))
  await page.screenshot({ path: join(directory, `review-${stage}-${project}.png`), fullPage: true, animations: 'disabled' })
}

const materials = {
  feature: '均衡配置权益与固收基金', strategy: '根据风险预算分散配置', warning: '基金净值可能波动',
  manager: '组合研究团队', rationale: '根据各资产权重、波动与持有期限申报',
}

test('advisor revises a rejected snapshot, ops and committee approve the new version, customer sees only that version',
  async ({ page }, info) => {
    const failures: string[] = []
    page.on('pageerror', error => failures.push(error.message))
    await post(page.request, '/api/auth/login', { username: 'advisor1', password: 'PortfolioDemo26!' })
    const { id, code } = await post(page.request, '/api/products/import', { sourceType: 'STRATEGY', sourceCode: 'BALANCED' })
    const advisor = `/advisor/products?productId=${id}`
    const listing = `/api/market/listings/${id}`
    await page.goto(`/advisor/portfolio?productId=${id}`)
    await page.getByRole('link', { name: /填写送审材料/ }).click()
    await expect(page.getByRole('heading', { name: '送审材料' })).toBeVisible()
    await expect(page.getByText('投资期限为中期，无需双录，需要 CA 认证。')).toBeVisible()
    await page.getByLabel('组合特色').fill(materials.feature)
    await page.getByLabel('策略说明').fill(materials.strategy)
    await page.getByLabel('风险提示').fill(materials.warning)
    await page.getByLabel('负责人简介').fill(materials.manager)
    await page.getByLabel('评级依据').fill(materials.rationale)
    await page.getByRole('button', { name: '提交审核', exact: true }).click()
    await expect(page.getByLabel('产品名称')).toBeDisabled()
    await expect(page.getByLabel('产品送审')).toContainText('等待初审')

    await openReview(page, 'ops1', code)
    await expect(page.getByLabel('送审快照')).toContainText('5.00%')
    await page.getByRole('button', { name: '驳回', exact: true }).click()
    await expect(page.getByRole('alert')).toContainText('请填写驳回理由')
    await page.getByLabel('审核意见').fill('请明确组合名称')
    await page.getByRole('button', { name: '驳回', exact: true }).click()
    await expect(page.getByRole('status')).toContainText('已退回投顾')
    await switchTo(page, 'customer1', '/')
    expect((await page.request.get(listing)).status()).toBe(404)

    await switchTo(page, 'advisor1', advisor)
    await expect(page.getByLabel('产品送审')).toContainText('请明确组合名称')
    await expect(page.getByLabel('评级依据')).toHaveValue(materials.rationale)
    await page.getByLabel('产品名称').fill('远山均衡精选组合')
    await expect(page.getByRole('button', { name: '重新提交审核' })).toBeDisabled()
    await page.getByRole('button', { name: '保存草稿' }).click()
    await expect(page.getByRole('button', { name: '重新提交审核' })).toBeEnabled()
    await evidence(page, info.project.name, 'revision')
    await page.getByRole('button', { name: '重新提交审核' }).click()
    await expect(page.getByLabel('审核历史')).toContainText('共 2 轮')

    await openReview(page, 'ops1', code)
    await page.getByText('送审快照 · 远山均衡策略').click()
    await expect(page.getByLabel('审核历史')).toContainText('请明确组合名称')
    await page.getByRole('button', { name: '初审通过' }).click()
    await expect(page.getByRole('status')).toContainText('初审通过')

    await openReview(page, 'committee1', code)
    const facts = page.getByRole('region', { name: '送审快照', exact: true }).locator('dl.facts')
    await expect(facts.getByText('中期', { exact: true })).toBeVisible()
    await expect(facts.locator('div').filter({ hasText: '双录' })).toContainText('无需')
    await expect(facts.locator('div').filter({ hasText: 'CA 认证' })).toContainText('需要')
    await page.getByRole('button', { name: '终审通过并上架' }).click()
    await expect(page.getByRole('alert')).toContainText('请选择会签风险等级')
    await page.getByLabel('会签风险等级').selectOption('R4')
    await expect(page.getByRole('button', { name: '按评级差异退回' })).toBeVisible()
    await page.getByLabel('会签风险等级').selectOption('R3')
    await expect(page.getByRole('alert')).toHaveCount(0)
    await evidence(page, info.project.name, 'committee')
    await page.getByRole('button', { name: '终审通过并上架' }).click()
    await expect(page.getByRole('status')).toContainText('已上架 · 已发布')
    await expect(page.getByLabel('审核历史')).toContainText('已同步并发布')
    await page.reload()
    await page.getByRole('button', { name: '审核记录' }).click()
    await page.getByLabel('搜索审核产品').fill(code)
    await expect(page.getByLabel('审核历史')).toContainText('终审通过')
    await evidence(page, info.project.name, 'history')

    await switchTo(page, 'customer1', '/review')
    await expect(page.getByRole('heading', { name: '没有访问权限' })).toBeVisible()
    const result = await page.request.get(listing)
    expect(result.status()).toBe(200)
    const product = (await result.json()).data
    expect(product).toMatchObject({
      code, name: '远山均衡精选组合', version: 7, cashWeight: '5.00',
      investmentHorizon: 'MEDIUM', dualRecordingRequired: false, caRequired: true,
    })
    expect(JSON.stringify(product)).not.toContain(materials.rationale)
    expect((await page.request.get(`${listing}?version=1`)).status()).toBe(404)
    expect(failures).toEqual([])
  })

test('an outdated review cannot silently approve another stage', async ({ page }, info) => {
  test.skip(info.project.name !== '1440-no-preference', 'One real concurrent update')
  await post(page.request, '/api/auth/login', { username: 'advisor1', password: 'PortfolioDemo26!' })
  const { id, code } = await post(page.request, '/api/products/import', { sourceType: 'STRATEGY', sourceCode: 'INCOME' })
  await post(page.request, `/api/products/${id}/reviews`, { version: 1, materials })
  await openReview(page, 'ops1', code)
  await post(page.request, `/api/reviews/${id}/initial`, { version: 2, decision: 'APPROVE' })
  await page.getByRole('button', { name: '初审通过' }).click()
  await expect(page.getByRole('alert')).toContainText('已处理')
  await page.getByRole('button', { name: '重新加载队列' }).click()
  await expect(page.getByText('没有匹配的产品')).toBeVisible()
  await page.getByRole('button', { name: '审核记录' }).click()
  await expect(page.getByLabel('审核历史')).toContainText('等待终审')
})
