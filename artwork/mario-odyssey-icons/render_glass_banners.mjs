// Transparent character layers for the Odyssey Glass theme's runtime-drawn cards.
// Run with: node render_glass_banners.mjs
import { createRequire } from 'node:module';
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { execFile } from 'node:child_process';
import { promisify } from 'node:util';

const require = createRequire(import.meta.url);
const { chromium } = require('playwright');
const execFileAsync = promisify(execFile);
const root = path.dirname(fileURLToPath(import.meta.url));
const pack = path.resolve(root, '../../theme-packs/mario-odyssey-glass');
const manifest = JSON.parse(await fs.readFile(path.join(root, 'manifest.json')));
const config = JSON.parse(await fs.readFile(path.join(pack, 'config.json')));

const bannerIds = [...new Set(Object.values(config.app_banners))].map(reference =>
  path.basename(reference).replace(/\.webp$/, ''));
const characters = new Map(manifest.map(entry => [entry.id, entry.image]));
if (bannerIds.length !== 16 || bannerIds.some(id => !characters.has(id))) {
  throw new Error(`Unexpected Glass banner mapping: ${bannerIds.join(', ')}`);
}

const browser = await chromium.launch({ headless: true, ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : {}) });
const staging = await fs.mkdtemp(path.join(root, '.odyssey-glass-banners-'));
try {
  const page = await browser.newPage({ viewport: { width: 384, height: 216 }, deviceScaleFactor: 1 });
  await page.setContent(`<style>
    html, body { margin: 0; width: 384px; height: 216px; background: transparent; overflow: hidden; }
    #art { width: 384px; height: 216px; position: relative; }
    #art img { position: absolute; width: 90%; height: 86%; left: 5%; bottom: 7%; object-fit: contain;
               object-position: center bottom; filter: drop-shadow(0 5px 4px #07182866); }
  </style><div id="art"><img></div>`);
  const image = page.locator('#art img');
  for (const id of bannerIds) {
    const character = await fs.readFile(path.join(root, characters.get(id)));
    await image.evaluate((element, source) => element.src = source,
      `data:image/png;base64,${character.toString('base64')}`);
    await image.evaluate(element => element.decode());
    const png = path.join(staging, `${id}.png`);
    const webp = path.join(staging, `${id}.webp`);
    await page.locator('#art').screenshot({ path: png, omitBackground: true });
    await execFileAsync('cwebp', ['-quiet', '-lossless', png, '-o', webp]);
    await fs.unlink(png);
  }
  // Every conversion above has completed before any installed pack asset is replaced.
  for (const id of bannerIds) {
    await fs.rename(path.join(staging, `${id}.webp`), path.join(pack, 'banners', `${id}.webp`));
  }
  console.log(JSON.stringify({ banners: bannerIds.length, size: [384, 216], alpha: true }));
} finally {
  await browser.close();
  await fs.rm(staging, { recursive: true, force: true });
}
