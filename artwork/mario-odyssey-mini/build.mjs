// Exports assets for a gallery of miniature worlds. No changes to either parent pack.
import fs from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {createRequire} from 'node:module';
import {execFileSync} from 'node:child_process';
import {tmpdir} from 'node:os';

const here = path.dirname(fileURLToPath(import.meta.url));
const source = path.join(here, 'originals');
const pack = path.resolve(here, '../../theme-packs/mario-odyssey-mini');
const figures = path.resolve(here, '../mario-odyssey-icons/characters');
const config = JSON.parse(await fs.readFile(path.join(pack, 'config.json'), 'utf8'));
const scenes = Object.keys(config.wallpaper_names);
const require = createRequire(path.join(here, '../mario-odyssey-wallpapers/package.json'));
const {chromium} = require('playwright');

// The order is the position of each display stand in the two transparent atlases.
// Character height and centre are calibrated separately for each silhouette.
const figuresByStand = [
  ['cast', 133, 190], ['bili', 154, 195], ['iqiyi', 153, 192], ['emby', 154, 193],
  ['player', 154, 192], ['115', 136, 190], ['tencent', 156, 201], ['weather', 157, 178],
  ['alarm', 149, 190], ['voice', 127, 192], ['light', 129, 191], ['calendar', 153, 196],
  ['gallery', 149, 191], ['manager', 146, 192], ['settings', 155, 190], ['video', 135, 190],
];
const expected = new Set(Object.values(config.app_banners));
if (scenes.length !== 9 || expected.size !== 16 ||
    figuresByStand.some(([name]) => !expected.has('banners/' + name + '.webp'))) {
  throw new Error('Update the asset layout to match the pack');
}
for (const dir of ['wallpapers', 'banners', 'icons']) {
  await fs.mkdir(path.join(pack, dir), {recursive: true});
}
const png = async file => 'data:image/png;base64,' + (await fs.readFile(file)).toString('base64');
const browser = await chromium.launch({headless: true});
const work = await fs.mkdtemp(path.join(tmpdir(), 'odyssey-mini-'));
try {
  const page = await browser.newPage();
  // All masters and the character artwork are local. Use the existing browser renderer for
  // layout and colour-managed canvas export. Maintain alpha outside the miniature stands.
  await page.evaluate(() => {
    window.canvas = (w, h) => {
      const c = document.createElement('canvas');
      c.width = w;
      c.height = h;
      const ctx = c.getContext('2d', {willReadFrequently: true});
      ctx.imageSmoothingQuality = 'high';
      return ctx;
    };
    window.loadImage = async data => {
      const image = new Image();
      image.src = data;
      await image.decode();
      return image;
    };
    window.sprite = (image, left, top, right, bottom) => {
      const width = right - left, height = bottom - top;
      const ctx = canvas(width, height);
      ctx.drawImage(image, left, top, width, height, 0, 0, width, height);
      const pixels = ctx.getImageData(0, 0, width, height).data;
      let x0 = width, x1 = -1, y0 = height, y1 = -1;
      for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
        if (pixels[4 * (y * width + x) + 3] < 75) continue;
        x0 = Math.min(x0, x);
        y0 = Math.min(y0, y);
        x1 = Math.max(x1, x);
        y1 = Math.max(y1, y);
      }
      if (x1 < x0 || y1 < y0) throw new Error('Empty sprite');
      const result = canvas(x1 - x0 + 7, y1 - y0 + 7);
      result.drawImage(ctx.canvas, 3 - x0, 3 - y0);
      return result.canvas;
    };
  });
  const saveWebp = async (data, dest) => {
    const tmp = path.join(work, 'frame.png');
    await fs.writeFile(tmp, Buffer.from(data.split(',')[1], 'base64'));
    execFileSync('cwebp', ['-quiet', '-lossless', '-m', '6', tmp, '-o', path.join(pack, dest)]);
  };
  const atlas = await png(path.join(source, 'tokens.png'));
  const tokens = await page.evaluate(async data => {
    const sheet = await loadImage(data);
    if (sheet.width !== 1254 || sheet.height !== 1254) throw new Error('Unexpected token sheet');
    // The scallop extends 18 pixels past the mathematical cell edge.
    const xs = [[0, 433, 820, 1254], [0, 446, 858, 1254], [0, 439, 825, 1254]];
    const ys = [0, 416, 822, 1254];
    return Array.from({length: 9}, (_, i) => {
      const row = Math.floor(i / 3), col = i % 3;
      const part = sprite(sheet, xs[row][col], ys[row], xs[row][col + 1], ys[row + 1]);
      const output = canvas(128, 128);
      const scale = 119 / Math.max(part.width, part.height);
      const w = part.width * scale, h = part.height * scale;
      output.shadowColor = '#291338a0';
      output.shadowBlur = 2.5;
      output.shadowOffsetY = 2;
      output.drawImage(part, (128 - w) / 2, (126 - h) / 2, w, h);
      return output.canvas.toDataURL();
    });
  }, atlas);
  for (const [i, file] of scenes.entries()) await saveWebp(tokens[i], config.wallpaper_coins[file]);

  for (const [i, [id, high, cx]] of figuresByStand.entries()) {
    if (i % 8 === 0) {
      const sheet = await png(path.join(source, i === 0 ? 'plinths-a.png' : 'plinths-b.png'));
      await page.evaluate(async data => { window.sheet = await loadImage(data); }, sheet);
    }
    const character = await png(path.join(figures, id + '.png'));
    const data = await page.evaluate(async ({i, id, high, cx, character}) => {
      const original = await loadImage(character);
      const figure = sprite(original, 0, 0, original.width, original.height);
      const column = i % 4, row = Math.floor((i % 8) / 4);
      const edges = [0, 443, 888, 1330, sheet.width];
      const stand = sprite(sheet, edges[column], row * 444, edges[column + 1], row ? sheet.height : 444);
      const ctx = canvas(768, 432);
      ctx.scale(2, 2);
      const w = 254, h = w * stand.height / stand.width * .87;
      ctx.save();
      ctx.shadowColor = '#10112680';
      ctx.shadowBlur = 10;
      ctx.shadowOffsetY = 8;
      ctx.drawImage(stand, (384 - w) / 2, 200 - h, w, h);
      ctx.restore();
      // Each figure sits on the central flat surface. Two busts have a curved lower edge.
      const grounded = 163;
      const hover = ['cast', 'voice', 'light', 'weather'].includes(id);
      const bottom = hover ? grounded - 7 : grounded + 2;
      const fw = high * figure.width / figure.height;
      const shadowW = Math.min(fw * .48, 62);
      ctx.save();
      ctx.translate(cx, grounded - 1);
      ctx.scale(shadowW, 10);
      const contact = ctx.createRadialGradient(0, 0, 0, 0, 0, 1);
      contact.addColorStop(0, hover ? '#2f1a3066' : '#2f1a3099');
      contact.addColorStop(1, '#2f1a3000');
      ctx.fillStyle = contact;
      ctx.fillRect(-1, -1, 2, 2);
      ctx.restore();
      if (id === 'emby' || id === 'gallery') {
        // Mount each half-length figure in a shallow brass bezel on its stand.
        const radius = id === 'emby' ? 53 : 47;
        const metal = ctx.createLinearGradient(cx - radius, 0, cx + radius, 0);
        ['#885215', '#ffe89c', '#b9761f', '#fff5b7', '#ab6514'].forEach(
            (colour, k) => metal.addColorStop(k / 4, colour));
        for (const [y, rx, ry, colour] of [
          [bottom - 6, radius, 10, '#6c3426'], [bottom - 8, radius, 10, metal],
          [bottom - 8, radius - 3, 7.7, id === 'emby' ? '#733022' : '#ba5482'],
        ]) {
          ctx.beginPath();
          ctx.ellipse(cx, y, rx, ry, 0, 0, Math.PI * 2);
          ctx.fillStyle = colour;
          ctx.fill();
        }
        ctx.beginPath();
        ctx.moveTo(0, 0);
        ctx.lineTo(384, 0);
        ctx.lineTo(384, bottom - 9);
        ctx.lineTo(cx + fw / 2, bottom - 9);
        ctx.quadraticCurveTo(cx, bottom + 7, cx - fw / 2, bottom - 9);
        ctx.lineTo(0, bottom - 9);
        ctx.closePath();
        ctx.clip();
      }
      ctx.shadowColor = '#18101c44';
      ctx.shadowBlur = 6;
      ctx.shadowOffsetY = 4;
      ctx.drawImage(figure, cx - fw / 2, bottom - high, fw, high);
      const final = canvas(384, 216);
      final.drawImage(ctx.canvas, 0, 0, 384, 216);
      return final.canvas.toDataURL();
    }, {i, id, high, cx, character});
    await saveWebp(data, 'banners/' + id + '.webp');
  }

  for (const file of scenes) {
    const original = path.join(source, file.replace(/\.jpg$/, '.png'));
    const data = await page.evaluate(async png => {
      const image = await loadImage(png);
      if (Math.abs(image.width / image.height - 16 / 9) > .02) throw new Error('Expected landscape master');
      const ctx = canvas(1920, 1080);
      const scale = Math.max(1920 / image.width, 1080 / image.height);
      const w = image.width * scale, h = image.height * scale;
      ctx.drawImage(image, (1920 - w) / 2, (1080 - h) / 2, w, h);
      return ctx.canvas.toDataURL('image/jpeg', .94);
    }, await png(original));
    await fs.writeFile(path.join(pack, 'wallpapers', file), Buffer.from(data.split(',')[1], 'base64'));
  }
  console.log('Exported 9 wallpapers, 9 tokens and 16 transparent character stands.');
} finally {
  await browser.close();
  await fs.unlink(path.join(work, 'frame.png')).catch(e => { if (e.code !== 'ENOENT') throw e; });
  await fs.rmdir(work);
}
