import { expect, test, type APIRequestContext } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'

// Only for a disposable local stack with #2–#6 installed. Creates and stops one training product.
if (process.env.PW_MARKET_INTEGRATION === '1') {
  test('获批配置通过专区进入同版适当性预检，停售后旧页面无法继续', async ({ page, playwright, baseURL }) => {
    expect(new URL(baseURL!).hostname).toBe('127.0.0.1')
    async function write(api: APIRequestContext, path: string, data: unknown, method = 'POST') {
      const token = (await (await api.get('/api/auth/csrf')).json()).data
      const response = await api.fetch(path, { method, headers: { [token.headerName]: token.token }, data })
      const body = await response.json()
      expect(response.status(), path + ' ' + body.message).toBe(200)
      return body.data
    }
    const staff = await playwright.request.newContext({ baseURL })
    const login = (api: APIRequestContext, username: string) =>
      write(api, '/api/auth/login', { username, password: 'PortfolioDemo26!' })
    async function switchTo(user: string) {
      await write(staff, '/api/auth/logout', {})
      await login(staff, user)
    }
    const directory = process.env.PW_SCREENSHOT_DIR
    async function capture(name: string) {
      if (!directory) return
      await mkdir(directory, { recursive: true })
      await page.screenshot({ path: join(directory, name + '.png'), fullPage: true, animations: 'disabled' })
    }
    try {
      await login(staff, 'advisor1')
      await login(page.request, 'customer1')
      const { id, code } = await write(staff, '/api/products/import', { sourceType: 'STRATEGY', sourceCode: 'BALANCED' })
      const detail = '/api/market/' + id
      const review = '/api/reviews/' + id
      const config = '/api/portfolio/products/' + id
      const initial = (await (await staff.get(config)).json()).data
      const funds = initial.funds.map(({ code, weight }: { code: string; weight: string }) => ({ code, weight }))
      const saved = await write(staff, config, { version: initial.version, funds, concentrationNote: '内部测试说明' }, 'PUT')
      const materials = { feature: '均衡配置', strategy: '分散配置权益与固收', manager: '实训投研组',
        warning: '净值可能波动', rationale: '仅供内部验证的评级依据' }
      const submission = await write(staff, '/api/products/' + id + '/reviews', { version: saved.version, materials })
      await switchTo('ops1')
      const accepted = await write(staff, review + '/initial', { version: submission.version, decision: 'APPROVE' })
      expect((await page.request.get(detail)).status()).toBe(404)
      await switchTo('committee1')
      const final = await write(staff, review + '/final', { version: accepted.version, decision: 'APPROVE', riskLevel: 'R3' })
      const version = final.listing.syncedVersion
      expect(final.rounds[0].submittedVersion).toBe(saved.version)
      expect(version).toBe(final.listing.version)
      expect((await page.request.get('/api/market/listings/' + id + '?version=' + saved.version)).status()).toBe(404)
      const snapshot = (await (await page.request.get('/api/market/listings/' + id)).json()).data
      expect(snapshot).toMatchObject({ productId: id, version })
      const market = (await (await page.request.get(detail)).json()).data
      expect(market?.product).toMatchObject({ id, code, version })
      expect(snapshot.funds).toEqual(saved.funds)
      expect(market.target.cash).toBe(snapshot.cashWeight)
      expect(market.target.funds).toHaveLength(snapshot.funds.length)
      for (const row of market.target.funds) expect(snapshot.funds).toContainEqual(expect.objectContaining(row))
      expect(JSON.stringify(market)).not.toMatch(/ownerId|concentrationNote|内部测试说明|评级依据|rationale|reviewReason/)
      expect(market.report).toBeNull()
      expect(market.performance.points).toEqual([])
      const list = async () => (await (await page.request.get('/api/market?q=' + code)).json()).data
      expect((await list()).items[0].product).toEqual(market.product)
      console.log({ id, code, savedVersion: saved.version, submittedVersion: final.rounds[0].submittedVersion,
        publishedVersion: version, marketVersion: market.product.version, funds: market.target.funds.length, cash: market.target.cash })
      await page.goto('/market?id=' + id)
      const action = page.getByRole('button', { name: /模拟签约/ })
      await expect(action).toBeVisible()
      await capture('stack-market')
      const precheck = page.waitForResponse(r => r.url().includes('/api/orders/suitability-checks?'))
      await action.click()
      await expect(page).toHaveURL(baseURL + '/orders?productId=' + id + '&version=' + version)
      const checked = await precheck
      expect(checked.status()).toBe(200)
      expect(new URL(checked.url()).searchParams.get('version')).toBe(String(version))
      expect(new URL(checked.url()).searchParams.get('productId')).toBe(id)
      await expect(page.locator('.result-badge')).toBeVisible()
      console.log('precheck', checked.status(), await page.locator('.result-badge').textContent())
      await capture('stack-check')
      await page.goBack()
      await expect(action).toBeVisible()
      await switchTo('ops1')
      await write(staff, review + '/stop', { version, reason: '隔离联测结束' })
      await action.click()
      await expect(page.locator('.detail [role=alert]')).toContainText('产品不存在或暂未开放')
      await expect(action).toHaveCount(0)
      await expect(page.locator('.market .item[href*="' + id + '"]')).toHaveCount(0)
      await expect(page).toHaveURL(baseURL + '/market?id=' + id)
      expect((await list()).total).toBe(0)
      expect((await page.request.get(detail)).status()).toBe(404)
      console.log('stopped', { total: 0, detail: 404, navigationBlocked: true })
      await capture('stack-stopped')
    } finally {
      await staff.dispose()
    }
  })
}
