// Build a self-contained visual review. The ZIP only needs a single preview JPEG.
import {createRequire} from 'node:module';
import fs from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath, pathToFileURL} from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const require = createRequire(path.join(here, '../mario-odyssey-wallpapers/package.json'));
const {chromium} = require('playwright');
const packs = path.resolve(here, '../../theme-packs');
const out = path.join(here, 'proofs');
const apps = [
  ['cast', '无线投屏'], ['bili', '云视听小电视'], ['iqiyi', '直播电视'], ['emby', 'Emby'],
  ['player', '高清播放器'], ['115', '115生活'], ['tencent', '腾讯视频'], ['weather', '天气'],
  ['alarm', '定时提醒'], ['voice', '小爱同学'], ['light', '幻彩随影'], ['calendar', '日历'],
  ['gallery', '相册'], ['manager', '电视管家'], ['settings', '设置'], ['video', '每日视频'],
];
const fallback = 'data:image/svg+xml;base64,' + Buffer.from(
  '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128"><circle cx="64" cy="64" r="54" fill="#e5b23f" stroke="#301a3f" stroke-width="8"/><circle cx="64" cy="64" r="35" fill="none" stroke="#fff0a8" stroke-width="5"/><path d="M54 39h20v50H54z" fill="#9e6318"/></svg>'
).toString('base64');

async function load(name) {
  const folder = path.join(packs, name);
  const read = async file => JSON.parse(await fs.readFile(path.join(folder, file), 'utf8'));
  const data = async (file, mime) => 'data:' + mime + ';base64,' +
      (await fs.readFile(path.join(folder, file))).toString('base64');
  const config = await read('config.json');
  const manifest = await read('manifest.json');
  const cards = await Promise.all(apps.map(async ([id, label]) => ({
    label, image: await data('banners/' + id + '.webp', 'image/webp'),
  })));
  const scenes = [];
  for (const file of Object.keys(config.wallpaper_names).sort()) {
    const coin = config.wallpaper_coins[file];
    const mood = Object.keys(config.wallpaper_moods).find(key => config.wallpaper_moods[key].includes(file));
    scenes.push({
      file, name: config.wallpaper_names[file], mood, tint: config.wallpaper_tints[file],
      wall: await data('wallpapers/' + file, 'image/jpeg'),
      coin: coin ? await data(coin, 'image/webp') : fallback,
    });
  }
  return {name: manifest.name, scenes, cards, dim: config.wallpaper_dim / 100};
}

const mini = await load('mario-odyssey-mini');
const glass = await load('mario-odyssey-glass');
if (mini.scenes.map(s => s.file).join() !== glass.scenes.map(s => s.file).join()) {
  throw Error('Both packs must use the same scenes for side-by-side review.');
}
const font = await fs.readFile(path.join(packs, 'mario-odyssey-mini/fonts/fredoka.ttf'));
const template = await fs.readFile(path.join(here, 'preview-template.html'), 'utf8');
const html = template.replace('__FONT__', font.toString('base64'))
    .replace('__PACKS__', () => JSON.stringify([mini, glass]).replaceAll('<', '\\u003c'));
await fs.mkdir(out, {recursive: true});
const preview = path.join(out, 'preview.html');
await fs.writeFile(preview, html);
const browser = await chromium.launch({headless: true});
try {
  const page = await browser.newPage({viewport: {width: 1920, height: 1080}});
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  await page.goto(pathToFileURL(preview).href);
  const shoot = (selector, filename) => page.locator(selector).screenshot({
    type: 'jpeg', quality: 94, path: path.join(out, filename),
  });
  const desktops = [];
  for (const [i, scene] of mini.scenes.entries()) {
    await page.evaluate(async index => { show(index); await ready(); }, i);
    const file = scene.file.replace('.jpg', '-desktop.jpg');
    const image = await shoot('#screen', file);
    desktops.push('data:image/jpeg;base64,' + image.toString('base64'));
  }
  await shoot('#assets', 'cards-coins.jpg');
  await page.evaluate(async images => {
    const sheet = document.createElement('div');
    sheet.id = 'sheet';
    sheet.style.cssText = 'display:grid;grid-template-columns:repeat(3,1fr);gap:9px;padding:12px';
    for (const src of images) {
      const image = new Image();
      image.src = src;
      image.style.width = '100%';
      sheet.append(image);
    }
    document.body.append(sheet);
    await Promise.all([...document.images].map(i => i.decode()));
  }, desktops);
  await shoot('#sheet', 'contact-sheet.jpg');
  if (errors.length) throw Error(errors.join('\n'));
  console.log('Exported 9 desktops, a contact sheet, an asset sheet and ' + preview);
} finally {
  await browser.close();
}
