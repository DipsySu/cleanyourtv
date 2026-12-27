# 奥德赛 · 掌上王国

[桌面示意](../../theme-packs/mario-odyssey-mini/preview.jpg) · [可直接打包的目录](../../theme-packs/mario-odyssey-mini/) · [分时轮换和预览](../../theme-packs/THEME-STUDIO.zh-CN.md)

`mario-odyssey-mini` 是独立的外置主题。它与王国之旅、玻璃王国使用不同的 ID，可同时安装。启动器需要支持 ZIP 字体、图标、玻璃程序坞和分时壁纸。默认六列，程序坞下方留零行。电视里已经选定的列数和行数优先。

| 时段 | 三个场景 | 对应的珐琅硬币 |
| --- | --- | --- |
| 上午 | 海之国、森之国、蘑菇王国 | 扇贝、螺母、蘑菇 |
| 午后 | 沙之国、失落之国、料理之国 | 倒金字塔、叶子、番茄 |
| 夜间 | 帽子之国、都市之国、月之国 | 礼帽、天际线、星月 |

每分钟在当前组内顺序轮换。九个场景各有自己的程序坞色调。固定壁纸和关闭壁纸的设置仍优先。

## 素材

- `originals/` 保存九张微缩王国的 PNG 母版、两张透明底座图集、一张透明硬币图集和对应的 `.prompt.txt`。同名提示词记录画面设计和构图调整。第一张城堡的材质参考留在 `references/`。
- 16 张透明卡片沿用项目内的[角色原画](../mario-odyssey-icons/characters/)，按不同轮廓安排底座、大小、位置和接触阴影。两张半身像另有黄铜托边。应用映射沿用玻璃王国，卡片内没有应用图标和文字。
- 壁纸以等比例铺满方式从 1672×941 母版导出为 1920×1080 JPEG。卡片为 384×216，硬币为 128×128，均使用带透明通道的无损 WebP。ZIP 只包含桌面运行和预览所需的文件。
- [角色来源](../mario-odyssey-icons/SOURCES.md)与[美术素材说明](../mario-odyssey-icons/LICENSE-ASSETS.md)适用于这里沿用的角色。Fredoka 字体沿用玻璃王国的文件，授权见 [SIL OFL](../../theme-packs/FONT-LICENSE-FREDOKA-OFL.txt)。

## 从仓库根目录重建

准备 Node.js、Python 3 和 WebP 工具集中的 `cwebp`。与壁纸项目共用 Playwright 和 Chromium。

```sh
npm --prefix artwork/mario-odyssey-wallpapers install --no-package-lock
artwork/mario-odyssey-wallpapers/node_modules/.bin/playwright install chromium
node artwork/mario-odyssey-mini/build.mjs
node artwork/mario-odyssey-mini/preview.mjs
cp artwork/mario-odyssey-mini/proofs/09-mushroom-desktop.jpg theme-packs/mario-odyssey-mini/preview.jpg
mkdir -p dist
python3 tools/theme_pack.py pack theme-packs/mario-odyssey-mini dist/mario-odyssey-mini-v1.zip
python3 tools/theme_pack.py inspect dist/mario-odyssey-mini-v1.zip
python3 -m unittest discover -s tests -p 'test_theme_pack*.py'
```

打开本地 `proofs/preview.html`，用左右键切换场景，可隐藏整个桌面或对比玻璃王国。页面内嵌两套资源，可以离线打开。桌面示意按小米电视六个常用入口排版，固定使用示例日期和时间，旧版的两枚默认金币为示意图。实际桌面由启动器根据电视应用、系统语言和偏好绘制。
