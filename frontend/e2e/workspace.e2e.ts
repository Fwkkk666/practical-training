import { expect, test, type Page } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'

const password = 'PortfolioDemo26!'

async function enterCredentials(page: Page, username: string) {
  await page.getByLabel('用户名').fill(username)
  await page.getByLabel('密码').fill(password)
}

async function signIn(page: Page, username: string) {
  await enterCredentials(page, username)
  await page.getByRole('button', { name: '登录', exact: true }).click()
}

async function evidence(page: Page, name: string) {
  const directory = process.env.PW_SCREENSHOT_DIR
  if (!directory) return
  await mkdir(directory, { recursive: true })
  await page.screenshot({ path: join(directory, `${name}.png`), animations: 'disabled' })
}

async function noHorizontalOverflow(page: Page) {
  expect(await page.evaluate(() =>
    document.documentElement.scrollWidth <= document.documentElement.clientWidth,
  )).toBe(true)
}

test('keyboard login, navigation, refresh, logout and session rotation', async ({ page, context, viewport }, info) => {
  const mobile = (viewport?.width ?? 1440) <= 800
  const reduced = info.project.name.endsWith('-reduce')
  const failures: string[] = []
  page.on('pageerror', error => failures.push(error.message))

  await page.goto('/advisor/products')
  await expect(page).toHaveURL(/\/login\?next=/)
  await expect(page.getByLabel('用户名')).toBeFocused()
  await noHorizontalOverflow(page)
  if (info.project.name.startsWith('1440-') || info.project.name.startsWith('390-')) {
    await evidence(page, `${info.project.name}-登录`)
  }

  const passwordField = page.getByLabel('密码', { exact: true })
  await expect(passwordField).toHaveAttribute('type', 'password')
  await page.getByRole('button', { name: '显示登录口令' }).click()
  await expect(passwordField).toHaveAttribute('type', 'text')
  await page.getByRole('button', { name: '隐藏登录口令' }).press('Enter')
  await expect(passwordField).toHaveAttribute('type', 'password')
  if (mobile) await expect(page.locator('.fdr-shader__canvas')).not.toHaveAttribute('data-rendered')

  const band = page.locator('.band').first()
  expect(await band.evaluate(el => getComputedStyle(el).animationName))
    .toBe(reduced ? 'none' : 'reveal-band')

  const anonymous = (await context.cookies()).find(cookie => cookie.name === 'PORTFOLIO_SESSION')
  // A page load can restore /me without a cookie. Fetch a real anonymous CSRF session first.
  if (!anonymous) expect((await context.request.get('/api/auth/csrf')).status()).toBe(200)
  const preLogin = (await context.cookies()).find(cookie => cookie.name === 'PORTFOLIO_SESSION')
  expect(Boolean(preLogin?.httpOnly && preLogin.sameSite === 'Lax')).toBe(true)
  expect((await context.request.get('/api/reviews/access')).status()).toBe(401)

  let loginPosts = 0
  page.on('request', request => {
    if (request.method() === 'POST' && new URL(request.url()).pathname === '/api/auth/login') loginPosts++
  })
  await enterCredentials(page, 'advisor1')
  await page.getByLabel('密码').press('Enter')
  await expect(page.getByRole('heading', { name: '产品草稿', level: 1, exact: true })).toBeVisible()
  expect(loginPosts).toBe(1)
  const loggedIn = (await context.cookies()).find(cookie => cookie.name === 'PORTFOLIO_SESSION')
  expect(Boolean(loggedIn && preLogin && loggedIn.value !== preLogin.value)).toBe(true)
  await noHorizontalOverflow(page)

  const menuButton = page.getByRole('button', { name: '导航', exact: true })
  if (mobile) {
    await menuButton.tap()
    const drawer = page.getByRole('dialog')
    await expect(drawer).toBeInViewport({ ratio: .95 })
    if (reduced) {
      expect(await drawer.evaluate(el => getComputedStyle(el).transitionDuration)).toBe('0s')
    }
    if (info.project.name.startsWith('390-')) await evidence(page, `${info.project.name}-导航`)
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toBeHidden()
    await expect(menuButton).toBeFocused()
    await menuButton.tap()
  }
  const nav = page.getByRole('navigation', { name: '业务导航' })
  await expect(nav.getByRole('link', { name: '产品草稿' })).toHaveAttribute('aria-current', 'page')
  await nav.getByRole('link', { name: '基金配置' }).click()
  if (mobile) {
    await expect(page.getByRole('dialog')).toBeHidden()
  } else {
    await nav.getByRole('link', { name: '产品草稿' }).click()
    await nav.getByRole('link', { name: '基金配置' }).click()
    const active = nav.getByRole('link', { name: '基金配置' })
    await expect(active).toHaveAttribute('aria-current', 'page')
    if (reduced) await expect(active.locator('.nav-mark')).not.toHaveAttribute('style', /transform/)
  }
  await expect(page.getByRole('heading', { name: '基金配置' })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('heading', { name: '基金配置' })).toBeVisible()
  expect((await context.request.get('/api/reviews/access')).status()).toBe(403)
  await noHorizontalOverflow(page)
  if (info.project.name.startsWith('1440-') || info.project.name.startsWith('390-')) {
    if (mobile) await menuButton.tap()
    await nav.getByRole('link', { name: '工作台' }).click()
    await expect(page.getByRole('heading', { name: '工作台' })).toBeVisible()
    if (mobile) await expect(page.getByRole('dialog')).toBeHidden()
    await evidence(page, `${info.project.name}-工作台`)
  }

  await page.getByRole('button', { name: '退出登录' }).click()
  await expect(page.getByRole('heading', { name: '登录工作台' })).toBeVisible()
  const oldSession = await context.request.get('/api/auth/me', {
    headers: { Cookie: `PORTFOLIO_SESSION=${loggedIn?.value}` },
  })
  expect(oldSession.status()).toBe(401)
  await page.goBack()
  await expect(page.getByRole('heading', { name: '登录工作台' })).toBeVisible()
  await expect(page.locator('.workspace-shell')).toHaveCount(0)
  expect(failures).toEqual([])
})

test('double submit, role switch, 403 and 404 through real backend', async ({ page, context }, info) => {
  test.skip(!info.project.name.startsWith('1440-'), 'Desktop coverage for role switching')
  await page.goto('/login')
  await expect(page.getByRole('heading', { name: '登录工作台' })).toBeVisible()
  await enterCredentials(page, 'ops1')
  let posts = 0
  page.on('request', request => {
    if (request.method() === 'POST' && new URL(request.url()).pathname === '/api/auth/login') posts++
  })
  await page.getByRole('button', { name: '登录', exact: true }).evaluate(button => {
    const form = (button as HTMLButtonElement).form!
    form.requestSubmit()
    form.requestSubmit()
  })
  await expect(page.locator('.identity-role')).toContainText('运营初审')
  expect(posts).toBe(1)
  let access = await context.request.get('/api/reviews/access')
  expect(access.status()).toBe(200)
  expect((await access.json()).data.stages).toEqual(['initial'])

  await page.getByRole('button', { name: '退出登录' }).click()
  await signIn(page, 'committee1')
  await expect(page.locator('.identity-role')).toContainText('投委会终审')
  access = await context.request.get('/api/reviews/access')
  expect((await access.json()).data.stages).toEqual(['final'])

  await page.getByRole('button', { name: '退出登录' }).click()
  await signIn(page, 'customer2')
  await expect(page.locator('.identity-role')).toContainText('customer2')
  await expect(page.getByRole('link', { name: '产品审核' })).toHaveCount(0)
  await page.goto('/review')
  await expect(page.getByRole('heading', { name: '没有访问权限' })).toBeVisible()
  expect((await context.request.get('/api/reviews/access')).status()).toBe(403)
  await page.goto('/unknown-route')
  await expect(page.getByRole('heading', { name: '页面不存在' })).toBeVisible()
})

test('connection failure offers retry and restores real identity', async ({ page, context }, info) => {
  test.skip(info.project.name !== '1440-no-preference', 'Single real network recovery scenario')
  await page.goto('/login')
  await signIn(page, 'customer1')
  await expect(page.locator('.identity-role')).toContainText('customer1')
  await context.setOffline(true)
  await page.evaluate(() => document.dispatchEvent(new Event('visibilitychange')))
  await expect(page.getByRole('heading', { name: '暂时无法加载工作台' })).toBeVisible()
  await expect(page.locator('.workspace-shell')).toHaveCount(0)
  await context.setOffline(false)
  await page.getByRole('button', { name: '重试' }).click()
  await expect(page.locator('.identity-role')).toContainText('customer1')
})

test('expired server session returns to login after refresh', async ({ page }, info) => {
  const seconds = Number(process.env.PW_SESSION_TIMEOUT_SECONDS)
  test.skip(info.project.name !== '1440-no-preference' || !seconds,
    'Set a short backend SESSION_TIMEOUT and PW_SESSION_TIMEOUT_SECONDS to exercise actual expiry')
  test.setTimeout(Math.max(45_000, (seconds + 15) * 1000))
  await page.goto('/login')
  await signIn(page, 'advisor2')
  await expect(page.locator('.identity-role')).toContainText('advisor2')
  // Idle with no requests to the service so the container times out the real session.
  await new Promise(resolve => setTimeout(resolve, (seconds + 2) * 1000))
  await page.reload()
  await expect(page.getByRole('heading', { name: '登录工作台' })).toBeVisible()
  await expect(page.locator('.workspace-shell')).toHaveCount(0)
})
