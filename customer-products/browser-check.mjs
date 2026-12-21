// 可选端到端检查，需本地 Playwright 和 Chromium。
import assert from 'node:assert/strict';
const { chromium } = await import(process.env.PLAYWRIGHT_PATH || 'playwright');
const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH });
try {
  for (const width of [1366, 390, 320, 820]) {
    const page = await browser.newPage({ viewport: { width, height: 940 } });
    page.setDefaultTimeout(4000);
    const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    const url = 'http://127.0.0.1:' + (process.env.PORT ?? 5175);
    const checkWidth = async () => {
      assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), '横向溢出 ' + width);
    };
    await page.goto(url);
    await page.locator('.item').first().waitFor();
    await checkWidth();
    if (width <= 800) await page.locator('.item').first().click();
    const plot = page.locator('#plot svg');
    await plot.waitFor();
    await checkWidth();
    if (process.env.PREVIEW) await page.screenshot({ path: process.env.PREVIEW + width + '.png', fullPage: true });
    const oldPath = await plot.locator('path[stroke="#285bef"]').getAttribute('d');
    const gain = await page.locator('.legend b').first().textContent();
    await page.click('[data-period="1m"]');
    await page.waitForSelector('[data-period="1m"][aria-pressed=true]');
    assert.notEqual(await plot.locator('path[stroke="#285bef"]').getAttribute('d'), oldPath);
    assert.notEqual(await page.locator('.legend b').first().textContent(), gain);
    await plot.hover();
    assert.match(await page.locator('.tooltip').textContent(), /本组合/);
    await page.click('[data-tab="1"]');
    assert.match(await page.locator('#content').textContent(), /26.30%/);
    await page.click('[data-tab="2"]');
    assert.match(await page.locator('#content').textContent(), /投资策略/);
    await page.click('[data-tab="3"]');
    assert.match(await page.locator('#content').textContent(), /100,000/);
    await page.click('#sign');
    assert.match(await page.locator('#payload').textContent(), /p1 .*版本 2/);
    await page.keyboard.press('Escape');
    await page.evaluate(() => window.addEventListener('subscription:start', e => {
      e.preventDefault();
      window.received = e.detail;
    }));
    await page.click('#sign');
    assert.deepEqual(await page.evaluate(() => window.received), { productId: 'p1', version: 2 });
    if (width <= 800) await page.click('#back');
    await page.click('#next');
    await page.locator('.item').filter({hasText:'远山稳健新选'}).click();
    await page.waitForSelector('#plot .empty');
    await page.click('[data-tab="1"]');
    assert.match(await page.locator('#content').textContent(), /暂无可披露/);
    if (width <= 800) await page.click('#back');
    await page.selectOption('#risk','R3');
    await page.waitForSelector('#count:text("2 只")');
    await page.fill('#search','远山');
    await page.waitForSelector('#count:text("1 只")');
    await page.fill('#search','不存在');
    await page.waitForSelector('#list .empty');
    await page.goto(url + '/?id=draft');
    await page.waitForSelector('#detail .empty:has-text("暂未开放")');
    assert.deepEqual(errors, []);
    await page.close();
    console.log(width + 'px 通过');
  }
} finally {
  await browser.close();
}
