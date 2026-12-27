# 主题工作台

主题工作台把主题的浏览、分时壁纸和版本维护放在同一处。主题包仍是 ZIP 文件，导入后由电视本机保存和校验。

## 电视上的使用

1. 打开启动器设置，进入「主题」。焦点停在任一主题时，右侧预览会即时改成该主题的壁纸、顶栏、程序坞和应用卡片。此时没有写入电视设置，也不会改变正在使用的主题。
2. 有 `wallpaper_moods` 的主题会在预览下方显示时段。按遥控器左、右键可依次预演上午、午后和夜间。这个操作只影响预览，按确认应用主题时，电视会按当时的实际时间选择时段。
3. 在主题项上按确认可应用。按菜单键或长按确认可打开版本管理，可查看当前版本和保留的上一版本，并执行回退或删除。

预览会保留本机设置的应用列数和程序坞下方行数。程序坞可用独立的列数。预览呈现静态画面，不播放动效。预览不写入这些选项。

固定壁纸和「关闭壁纸」优先级更高。当前主题恢复「跟随主题」后会重新按时段切换。实际更换主题或版本会重置固定或关闭壁纸的选择，列数和行数会保留。分时预演也不会修改固定选择。

## 分时壁纸

在主题的 `config.json` 中，`wallpaper_moods` 用实际存在的 `wallpapers/` 文件名分组。

```json
{
  "wallpaper_moods": {
    "morning": ["04-seaside.jpg", "05-wooded.jpg", "09-mushroom.jpg"],
    "evening": ["03-sand.jpg", "06-lost.jpg", "07-luncheon.jpg"],
    "night": ["01-cap.jpg", "02-metro.jpg", "08-moon.jpg"]
  }
}
```

时段使用电视的本地日期、时区和启动器配置的位置计算日出、日落。上午从日出到 12:00，午后从 12:00 到日落后 30 分钟，夜间为其余时间。没有可用位置时，使用 07:00 日出和 18:30 日落作为稳定的离线兜底。

设置 `wallpaper_rotation_minutes` 时按原有间隔在组内轮换。设为 0 或省略时，仅在需要切换时段时更换图片。某个时段未配置或组内文件不可用时，轮播会回退到主题的全部壁纸。导入校验会拒绝不存在的文件名、空数组、重复文件名和未知时段名。

### 奥德赛 · 玻璃王国 v3

`mario-odyssey-glass` v3 使用上面的九张壁纸。上午会在海之国、森之国和蘑菇王国中轮播。午后会在沙之国、失落之国和料理之国中轮播。夜间会在帽子之国、都市之国和月之国中轮播。

## 版本规则

每个主题保留当前版本和上一版本。相同版本且内容相同的 ZIP 是重复导入，不会重复创建版本，也不会重置固定壁纸。相同版本而内容不同，或导入比当前版本旧的包，需要明确选择替换。

回退会交换当前版本和上一版本，方便再次前进。删除只允许删除未启用的主题，当前主题不能删除。版本管理窗口会显示上一次安装的版本。

## 命令行

以下示例使用小米兼容包名。先在仓库根目录设置环境变量并将 TV_IP 替换为电视地址。导入前工具会先校验 ZIP，之后才连接电视。

```sh
export TV_HOST=TV_IP
python3 tools/theme_pack.py pack theme-packs/mario-odyssey-glass dist/mario-odyssey-glass-v3.zip
python3 tools/theme_pack.py inspect dist/mario-odyssey-glass-v3.zip
tools/venv/bin/python tools/theme_pack.py install --package com.ts.launcher --activate dist/mario-odyssey-glass-v3.zip
tools/venv/bin/python tools/theme_pack.py list --package com.ts.launcher
tools/venv/bin/python tools/theme_pack.py rollback --package com.ts.launcher mario-odyssey-glass
# 仅在确定要删除未启用的主题及其历史时执行
# tools/venv/bin/python tools/theme_pack.py remove --package com.ts.launcher THEME_ID --yes
```

需要有意覆盖同版本内容或降级版本时，加入 `--replace`。

```sh
tools/venv/bin/python tools/theme_pack.py install --package com.ts.launcher --replace dist/mario-odyssey-glass-v3.zip
```

## 旧版启动器

`wallpaper_moods`、实时预览和版本管理需要包含主题工作台的新 APK。旧 APK 不认识分时壁纸字段，可能拒绝导入带该字段的 ZIP，也没有回退和删除接口。先更新 APK，再导入新主题包。旧 APK 的普通主题包和已有的 `pack`、`inspect`、`install`、`list`、`activate` 命令保持可用。
