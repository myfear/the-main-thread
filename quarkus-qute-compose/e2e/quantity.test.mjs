import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { chromium } from 'playwright';

const orderUrl = new URL('/orders/42', process.env.BASE_URL ?? 'http://localhost:8080').href;
const quantitySelector = 'input[name="quantity"]';
let browser;

async function resetQuantity() {
  const response = await fetch(orderUrl, {
    method: 'POST',
    body: new URLSearchParams({ quantity: '2' }),
  });
  assert.ok(response.ok, `Could not reset the order (HTTP ${response.status})`);
}

before(async () => {
  browser = await chromium.launch({ channel: process.env.PLAYWRIGHT_CHANNEL });
  await resetQuantity();
});

after(async () => {
  if (browser) {
    try {
      await resetQuantity();
    } finally {
      await browser.close();
    }
  }
});

async function submitQuantity(page, value) {
  const submitButton = page.getByRole('button', { name: 'Save quantity' });
  const [request] = await Promise.all([
    page.waitForRequest(req => req.method() === 'POST' && req.url() === orderUrl),
    submitButton.click(),
  ]);
  assert.equal(new URLSearchParams(request.postData()).get('quantity'), String(value));
  await page.getByText(`Saved quantity: ${value}`, { exact: true }).waitFor();
}

test('a native form submits an edited quantity with JavaScript disabled', async () => {
  const context = await browser.newContext({ javaScriptEnabled: false });
  try {
    const page = await context.newPage();
    await page.goto(orderUrl);
    const quantity = page.locator(quantitySelector);
    assert.equal(await quantity.inputValue(), '2');
    await quantity.fill('7');
    await submitQuantity(page, 7);
  } finally {
    await context.close();
  }
});

test('hydration adopts the edited server input and stepper changes reach the form POST', async () => {
  await resetQuantity();
  const context = await browser.newContext();
  let releaseScripts;
  const scriptsAllowed = new Promise(resolve => { releaseScripts = resolve; });
  try {
    const page = await context.newPage();
    await page.route('**/*', async route => {
      if (route.request().resourceType() === 'script') {
        await scriptsAllowed;
      }
      await route.continue();
    });
    await page.goto(orderUrl, { waitUntil: 'commit' });
    const quantity = page.locator(quantitySelector);
    const originalInput = await quantity.elementHandle();
    assert.equal(await quantity.inputValue(), '2');
    await quantity.fill('4');

    releaseScripts();
    await page.locator('#quantity-picker[data-hydrated="true"]').waitFor();
    const sameInput = await originalInput.evaluate(
      (node, selector) => node === document.querySelector(selector), quantitySelector);
    assert.ok(sameInput, 'The browser replaced the server-rendered input during hydration');
    assert.equal(await quantity.inputValue(), '4');

    async function step(buttonName, expectedValue) {
      await page.getByRole('button', { name: buttonName }).click();
      await page.waitForFunction(
        ([selector, value]) => document.querySelector(selector)?.value === value,
        [quantitySelector, expectedValue],
      );
    }

    await step('Increase quantity', '5');
    await step('Decrease quantity', '4');
    await step('Increase quantity', '5');
    await submitQuantity(page, 5);
  } finally {
    releaseScripts();
    await context.close();
  }
});
