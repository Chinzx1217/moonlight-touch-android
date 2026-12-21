# ML Touch (Moonlight Android touch mod)

> **仅供学习交流使用。** 本项目是 [moonlight-android](https://github.com/moonlight-stream/moonlight-android) 的非官方修改版，与 Moonlight 官方无关，按 GPL-3.0 许可证开源（与上游相同，见 `LICENSE.txt`）。
>
> **For learning and research use only.** This is an unofficial modification of
> [moonlight-android](https://github.com/moonlight-stream/moonlight-android), not affiliated with the
> Moonlight project, released under GPL-3.0 like upstream (see `LICENSE.txt`).

ML Touch adds touch controls for PC games that have no touch UI, when streaming from
[Sunshine](https://github.com/LizardByte/Sunshine). It installs beside the official app
(application id `com.mltouch.moonlight`).

## 功能 / Features

- **每次连接选择操作方式 / Control mode picker** at every connection, remembered per app:
  按键层：动作游戏 / 按键层：射击游戏 / 多点触控直传 / 触控板 / 触控板＋手柄 / 点哪里就点哪里 / 跟随设置页.
  触控板 is the trackpad mouse alone; 触控板＋手柄 adds the original on-screen gamepad.
- **多点触控直传 / Native multi-touch**: every finger is sent to the PC as a real touch (needs Sunshine with
  native pen/touch enabled). A banner at stream start says whether the host accepts touch.
  Four fingers open the keyboard.
- **按键层 / Key layer**: a stick that presses WASD, game keys, drag to look around, tap to click;
  layouts can be edited in the settings. Five fingers open the keyboard.
- **侧边栏 / Side bar** (all modes): a small handle on the screen edge — swipe inward to open, hold to move it.
  Latency, 键盘 (long-press = see-through keyboard), Win, sticky Alt+Tab, 快捷键 page, 画质 page
  (resolution / FPS / bitrate / gamepad type / 超低延迟模式, apply = reconnect), 自定义按键, 性能显示,
  陀螺仪瞄准, 电脑屏幕, 跟随客户端分辨率, and 结束串流 (two taps). Back asks before ending the stream.
- **时间和电量 / Time and battery** of the phone at the top of the side bar; tap one to keep it at the top left of
  the picture (off by default, takes no touches).
- **电脑屏幕 / PC screen**: while streaming, keep the PC's own monitor off or show the same picture on it (side bar
  tile, and 「电脑屏幕（串流时）」 in the settings). Needs a small helper program on the PC; without it the tile is grey.
- **跟随客户端分辨率 / Follow the client's resolution**: reconnects with this device's screen size; tap again for the
  PC's own size (1920×1080 when the PC does not report it).
- **声音播放在 / Sound output**: 客户端 (default), 电脑, or 两边同时 (from the next connection).
- **随时切换操作方式 / Switch control mode live**: the side bar's 「操作方式」 row switches between 多点触控,
  鼠标·点击, 触控板, 触控板＋手柄 and 按键层 during the stream, without reconnecting.
- **鼠标·点击 / Click mode**: a long press never becomes a right click — hold and drag to select text;
  a two-finger tap is the right click (also in the key layer's click-where-you-tap setting).
- **键盘 / Keyboards**: the system keyboard with our own editable key row above it, real IME text input
  (Chinese works, only committed text is sent, as text with the exact characters — no key repeat on a slow
  network), and a see-through multi-touch keyboard. The video moves up
  into the black space when a keyboard covers it. Portrait streaming works.
- **可移动透明键盘 / Movable see-through keyboard**: drag the bar on top (═══) to move it anywhere,
  「⤓ 贴底」 docks it at the bottom again, 「▾ 收起」 hides it. The position is remembered.
  When floating, drag a bottom corner to resize it; the size is remembered.
  「布局」 on the bar cycles three layouts: 手机 (default, big keys and a 符号 page), 分离 (two halves for the
  thumbs, the empty middle belongs to the game) and 完整 (a PC keyboard). A touch between keys goes to the nearest
  key, and 手机 / 分离 show the pressed character enlarged above the finger.
  High-contrast look (dark keys, white text with shadow) so it stays readable on any picture.
- **修饰键 / Modifiers**: Shift / Ctrl / Alt / Win on the see-through keyboard and the key row only light up on the
  phone; they reach the PC together with the next key and are let go right after (normal keys can still be
  held for games). Closing a keyboard, going to the background or ending the stream releases every key.
- **键盘把手 / Keyboard handle**: a second, orange edge handle — swipe inward to show or hide the see-through
  keyboard; hold to move it (on by default, switch 「键盘把手」).
- **把手外观 / Handle look**: length, thickness and opacity of both handles, on the side bar's 「⚙ 把手」 page
  (applied live) and in the settings.
- **自定义屏幕按键 / Custom on-screen keys** (off by default): any keyboard key, mouse button or gamepad
  button, placed anywhere, working in every mode.
- **性能显示 / Performance box** (off by default, each line switchable), **超低延迟模式 / ultra-low latency**
  (off by default), **陀螺仪 / gyro**: mouse aiming, or PlayStation pad motion sensors.
- Settings block 「触控操作（ML Touch）」 at the top of the settings page.

## Building

The GitHub Actions workflow (`.github/workflows/ci.yml`) builds one universal, unsigned release APK
(armeabi-v7a, arm64-v8a, x86, x86_64). Sign it with your own key (`zipalign` + `apksigner`).

Local build: Android Studio + NDK, `git submodule update --init --recursive`, then
`./gradlew assembleNonRootRelease`.

## Credits

Moonlight for Android by Cameron Gutman, Diego Waxemberg, Aaron Neyer, Andrew Hennessy and contributors.
