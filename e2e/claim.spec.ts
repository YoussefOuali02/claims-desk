import { Page, expect, test } from '@playwright/test';

const password = process.env['DEMO_PASSWORD']!;
// The smallest valid PNG: one white pixel.
const photo = {
  name: 'leak.png',
  mimeType: 'image/png',
  buffer: Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8/5+hHgAHggJ/PchI7wAAAABJRU5ErkJggg==',
    'base64',
  ),
};

/** Saves a README screenshot when SCREENSHOTS=1. */
async function snapshot(page: Page, name: string) {
  if (process.env['SCREENSHOTS']) {
    await page.screenshot({ path: `../docs/screenshots/${name}.png`, fullPage: true });
  }
}

async function signIn(page: Page, username: string) {
  await page.goto('/login');
  await expect(page).toHaveTitle('Claims Desk');
  await page.getByLabel('Username').fill(username);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('button', { name: 'Sign out' })).toBeVisible();
}

async function signOut(page: Page) {
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
}

async function fileClaim(page: Page): Promise<string> {
  await signIn(page, 'amira');
  await page.getByRole('link', { name: 'File a claim' }).click();
  // The customer's policy is chosen for them, with what it takes off and covers.
  await expect(page.getByText('Excess €150.00, cover up to €10,000.00')).toBeVisible();
  await page.getByLabel('When did it happen?').fill(new Date(Date.now() - 2 * 86_400_000).toISOString().slice(0, 10));
  await page.getByLabel('What happened?').fill('A pipe under the kitchen sink leaked and damaged the cabinet.');
  await page.getByLabel('Amount claimed').fill('850.50');
  await page.getByLabel('Photos or repair quote').setInputFiles(photo);
  await snapshot(page, 'file-a-claim');
  await page.getByRole('button', { name: 'Send claim' }).click();

  const reference = page.getByRole('heading', { name: /^CD-\d{6}$/ });
  await expect(reference).toBeVisible();
  return (await reference.textContent())!.trim();
}

async function takeIntoReview(page: Page, reference: string) {
  await signIn(page, 'hana');
  await page.getByRole('link', { name: reference }).click();
  await page.getByRole('button', { name: 'Start review' }).click();
  await expect(page.getByRole('button', { name: 'Approve' })).toBeVisible();
}

test('a customer files a claim, the handler approves an amount and it is paid', async ({ page }) => {
  const reference = await fileClaim(page);
  await signOut(page);

  await takeIntoReview(page, reference);
  await page.getByLabel('Amount to approve').fill('600');
  const sum = 'Excess €150.00, limit €10,000.00, customer receives €450.00';
  await expect(page.getByText(sum)).toBeVisible();
  await snapshot(page, 'review');
  await page.getByRole('button', { name: 'Approve' }).click();
  // The policy service records the payout and says so through Kafka; the page checks until it has.
  await expect(page.locator('header.title')).toContainText('Paid', { timeout: 30_000 });
  await expect(page.locator('.facts')).toContainText('€450.00');
  await signOut(page);

  await signIn(page, 'amira');
  await page.getByRole('link', { name: reference }).click();
  await expect(page.locator('header.title')).toContainText('Paid');
  await expect(page.locator('.facts')).toContainText('€450.00');
  await snapshot(page, 'paid');
});

test('the handler asks for more and the customer answers', async ({ page }) => {
  const reference = await fileClaim(page);
  await signOut(page);

  await takeIntoReview(page, reference);
  await page.getByLabel('Note to the customer').fill('Please send the plumber’s quote.');
  await page.getByRole('button', { name: 'Ask for more' }).click();
  await expect(page.getByText('Waiting for the customer')).toBeVisible();
  await signOut(page);

  await signIn(page, 'amira');
  await page.getByRole('link', { name: reference }).click();
  // Accented and currency characters must survive the form upload.
  const answer = 'Voilà le devis : 850,50 € — merci.';
  await page.getByLabel('Message').fill(answer);
  await page.getByLabel('Attach files').setInputFiles(photo);
  await page.getByRole('button', { name: 'Send answer' }).click();
  await expect(page.locator('header.title')).toContainText('In review');
  await expect(page.getByText(answer)).toBeVisible();
});

test('the handler sees a reading of a new claim', async ({ page }) => {
  // The stand-in reader needs no API key. Start the stack with AI_MODE=fake to run this.
  test.skip(process.env['AI_MODE'] !== 'fake', 'needs the stack started with AI_MODE=fake');
  const reference = await fileClaim(page);
  await signOut(page);

  await takeIntoReview(page, reference);
  const panel = page.locator('app-reading');
  await expect(panel).toContainText('Sample reading, no AI', { timeout: 30_000 });
  await expect(panel).toContainText('Suggests: Ask for more');
  await expect(panel).toContainText('No repair quote for a claim above €500');
  await expect(panel).toContainText('leak.png');

  await panel.getByRole('button', { name: 'Read again' }).click();
  await expect(panel).toContainText('Suggests: Ask for more', { timeout: 30_000 });
});

test('a session that runs out while a claim is being written loses nothing', async ({ page }) => {
  await signIn(page, 'amira');
  await page.getByRole('link', { name: 'File a claim' }).click();
  const description = 'A window was broken by a branch during the storm.';
  await page.getByLabel('What happened?').fill(description);
  await page.getByLabel('Amount claimed').fill('120.50');
  await page.getByLabel('When did it happen?').fill(new Date(Date.now() - 86_400_000).toISOString().slice(0, 10));
  // As the server sees a session that has expired: the request arrives without one.
  await page.context().clearCookies({ name: 'JSESSIONID' });
  await page.getByRole('button', { name: 'Send claim' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();

  await page.getByLabel('Username').fill('amira');
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();

  await expect(page.getByRole('heading', { name: 'File a claim' })).toBeVisible();
  await expect(page.getByText('You were signed out, so your claim was not sent.')).toBeVisible();
  await expect(page.getByLabel('What happened?')).toHaveValue(description);
  await expect(page.getByLabel('Amount claimed')).toHaveValue('120.5');
});
