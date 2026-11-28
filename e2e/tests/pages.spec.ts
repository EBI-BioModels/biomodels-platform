
import { expect, test, MODEL_ID, skipUnlessModelExists, waitForFoundation, watchProblems } from './support';

const PAGES: Array<[string, string, RegExp]> = [
  ['home', '', /BioModels/],
  ['search results', 'search?query=glycolysis', /Model Search/],
  ['FAQ', 'faq', /Frequently Asked Questions/],
  ['login', 'login/auth', /Login/],
  ['acknowledgements', 'acknowledgements', /Acknowledgements/],
  ['model', MODEL_ID, /\| BioModels/],
];

for (const [name, path, title] of PAGES) {
  test(`${name} page loads with Foundation and without errors`, async ({ page }) => {
    if (path === MODEL_ID) await skipUnlessModelExists(page);
    const problems = watchProblems(page);
    const response = await page.goto(path);
    expect(response?.status()).toBe(200);
    await expect(page).toHaveTitle(title);
    await waitForFoundation(page);
    const major = await page.evaluate(() => Number(String((window as any).Foundation.version).split('.')[0]));
    expect(major).toBe(6);
    // The masthead with the search box is part of every page.
    await expect(page.locator('#local-search-box')).toBeVisible();
    problems.assertClean();
  });
}

test('the acknowledgements card and page name Earlham and the Laboratory for Systems Medicine, with the Earlham and Florida logos', async ({ page }) => {
  const wording = /funded and hosted by the\s+Earlham Institute.*Laboratory for\s+Systems Medicine/s;
  for (const [path, area] of [['', '#acknowledgements'], ['acknowledgements', 'body']] as const) {
    await page.goto(path);
    await waitForFoundation(page);
    const scope = page.locator(area).first();
    await expect(scope).toContainText(wording);
    const logo = scope.locator('img[alt="Earlham Institute logo"]');
    await expect(logo).toBeVisible();
    const floridaAlt = 'University of Florida Laboratory for Systems Medicine logo';
    const florida = scope.locator(`img[alt="${floridaAlt}"]`);
    const order = await scope.locator(`img[alt="Earlham Institute logo"], img[alt="${floridaAlt}"]`)
      .evaluateAll((els) => els.map((e) => e.getAttribute('alt')));
    expect(order).toEqual(['Earlham Institute logo', floridaAlt]);
    await expect(logo.locator('xpath=ancestor::a[1]')).toHaveAttribute('href', 'https://www.earlham.ac.uk/');
    await expect(florida.locator('xpath=ancestor::a[1]'))
      .toHaveAttribute('href', 'https://systemsmedicine.pulmonary.medicine.ufl.edu/biomodels/');
    for (const image of [logo, florida]) {
      await expect(image).toBeVisible();
      // The image may still be loading when it becomes visible, so poll instead of reading naturalWidth once.
      await expect.poll(() => image.evaluate((e: HTMLImageElement) => e.naturalWidth)).toBeGreaterThan(0);
      // A logo must stay inside its column, also on a narrow screen.
      const box = (await image.boundingBox())!;
      const column = (await image.locator('xpath=ancestor::a[1]/..').boundingBox())!;
      expect(box.x + box.width).toBeLessThanOrEqual(column.x + column.width + 1);
    }
    // The size and spacing checks below rely on where the artwork sits in the Florida file.
    expect(await florida.evaluate((e: HTMLImageElement) => [e.naturalWidth, e.naturalHeight])).toEqual([2000, 800]);
    const earlhamBox = (await logo.boundingBox())!;
    const floridaBox = (await florida.boundingBox())!;
    // Both logos look the same size: the Florida file is blank for 19% of its width.
    expect(Math.abs(floridaBox.width * 0.8075 - earlhamBox.width) / earlhamBox.width).toBeLessThan(0.05);
    // The two artworks stay at least 48px apart, side by side or one above the other.
    const beside = floridaBox.x + floridaBox.width * 0.074 - (earlhamBox.x + earlhamBox.width);
    const below = floridaBox.y + floridaBox.height * 0.14 - (earlhamBox.y + earlhamBox.height);
    expect(Math.max(beside, below)).toBeGreaterThanOrEqual(48);
  }
});

test('past funders are off the home page card and shown small on the acknowledgements page', async ({ page }) => {
  const past = 'img[alt="EMBL logo"], img[alt="BBSRC logo"], img[alt="IMI logo"], img[alt="FP7 logo"], ' +
    'img[alt="SBML logo"]';
  await page.goto('');
  await waitForFoundation(page);
  await expect(page.locator('#acknowledgements img')).toHaveCount(2);
  await expect(page.locator('#acknowledgements')).not.toContainText('Previously');

  await page.goto('acknowledgements');
  await waitForFoundation(page);
  await expect(page.getByRole('heading', { name: 'Past funders' })).toBeVisible();
  await expect(page.locator('body')).toContainText(/Previously, BioModels was hosted by EMBL-EBI/);
  const logos = page.locator(past);
  await expect(logos).toHaveCount(5);
  for (const logo of await logos.all()) {
    await expect.poll(() => logo.evaluate((e: HTMLImageElement) => e.naturalWidth)).toBeGreaterThan(0);
    expect((await logo.boundingBox())!.height).toBeLessThanOrEqual(56);
  }
});

test('the acknowledgements page lists the current funders, then the past ones, and no developers section', async ({ page }) => {
  await page.goto('acknowledgements');
  await waitForFoundation(page);
  const headings = await page.getByRole('heading', { name: /^(BioModels (funders|developers)|Past funders)$/ })
    .allTextContents();
  expect(headings).toEqual(['BioModels funders', 'Past funders']);
  await expect(page.locator('body')).not.toContainText('BioModels is now developed and maintained');
  await expect(page.locator('img[alt="EMBL-EBI logo"]')).toHaveCount(0);
  const order = await page.locator('img[alt$="Laboratory for Systems Medicine logo"], ' +
    'img[alt="Earlham Institute logo"], img[alt="SBML logo"]')
    .evaluateAll((els) => els.map((e) => e.getAttribute('alt')));
  expect(order).toEqual(['Earlham Institute logo', 'University of Florida Laboratory for Systems Medicine logo',
    'SBML logo']);
});

test('an external link shows one arrow, the one served by the app', async ({ page }) => {
  for (const path of ['', 'acknowledgements']) {
    await page.goto(path);
    await waitForFoundation(page);
    const link = page.locator('a.external', { hasText: 'Earlham Institute' }).first();
    const style = await link.evaluate((a) => ({
      image: getComputedStyle(a).backgroundImage,
      added: getComputedStyle(a, '::after').content,
    }));
    expect(style.image).toContain('external_link.gif');
    expect(style.added).toBe('none');
  }
});
