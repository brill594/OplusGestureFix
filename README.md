# OplusGestureFix

An ultra-lightweight Xposed / LSPosed / Vector module that fixes the infamous **swipe-up-to-home lag and blank-screen pause (~850 ms)** when using third-party launchers (Microsoft Launcher, Nova, Niagara, Lawnchair, etc.) with full-screen gesture navigation on **OnePlus / OPPO (OxygenOS / ColorOS)**.

Tested on **OnePlus (Android 16 / OxygenOS / ColorOS 16)** with Microsoft Launcher and Vector (LSPosed).

---

## Root Cause

When a third-party launcher is set as the default Home app, full-screen gesture navigation (`TouchInteractionService` / Quickstep) remains bound to the stock `OplusLauncher` (`com.android.launcher`). Swiping home enters the fallback path (`FallbackSwipeHandler`), which hits **two separate bugs** in `OplusLauncher`:

1. **Missing `SWIPE_TO_HOME` spring configuration + ~450 ms invisible animation tail**
   - `OplusBaseSwipeUpHandler.createAppToHomeAnimation()` creates a `CustomRectFSpringAnim` to animate the closing app window.
   - For the stock launcher, `MultiAnimatorSet.play()` calls `setAnimParamByType(AnimType.SWIPE_TO_HOME)` (`stiffness = 220, damping = 0.85`).
   - For third-party launchers, `FallbackHomeAnimationFactory` does not override `createToHomeAnimRecord()` or `setAnimation(CustomRectFSpringAnim)`, so `CustomRectFSpringAnim` runs with default uninitialized constructor parameters (`stiffness = 200, damping = 1.0, minimumVisibleChange = 0.1px`, zero initial velocity).
   - That critically-damped spring takes **~850 ms** to settle below `0.075 px` — even though the window fades to invisible around ~300–350 ms — keeping `RecentsAnimation` locked and blocking taps on the third-party launcher for ~500 ms.

2. **500 ms blank-wallpaper hang (`PagedView.SNAP_MIN_DURATION = 500`)**
   - `AbsSwipeUpHandler` gates `finishCurrentTransitionToHome()` (which calls `RecentsController.finishInner()` to dismiss `RecentsActivity` and reveal the third-party launcher) on both `STATE_END_TARGET_ANIMATION_FINISHED` **and** `STATE_RECENTS_SCROLLING_FINISHED`.
   - Even when `endTarget == HOME`, `AbsSwipeUpHandler.handleNormalGestureEnd()` registers `mRecentsView.setOnPageTransitionEndCallback(...)` on the invisible `FallbackRecentsView`.
   - Because `PagedView` enforces `SNAP_MIN_DURATION = 500`, any slight horizontal movement during an upward swipe forces `RecentsController.finishInner()` to wait a full **500 ms** before dismissing `RecentsActivity`, leaving a blank wallpaper pause after the exit animation finishes.

---

## How OplusGestureFix Fixes It

All hooks apply **strictly** to `com.android.launcher` when `this instanceof FallbackSwipeHandler` (zero impact on the stock launcher or any other system animation):

1. **Eliminate the 500 ms blank-screen pause**: Hooks `AbsSwipeUpHandler.handleNormalGestureEnd` (and `OplusBaseSwipeUpHandler.resetPageScrollState`) to clear `mRecentsView`'s page transition callback and immediately set `GestureState.STATE_RECENTS_SCROLLING_FINISHED` when `endTarget == HOME`.
2. **Restore authentic ColorOS return animation**: Hooks `OplusBaseSwipeUpHandler.createAppToHomeAnimation` to call `CustomRectFSpringAnim.setAnimParamByType(AnimType.SWIPE_TO_HOME, false)` — preserving the native ColorOS shrink-and-fade curve without distorting stiffness or damping.
3. **Trim only the invisible tail**: Hooks `CustomRectFSpringAnim.onUpdate()` and calls `skipToEnd()` once `mCurrentProgress >= 0.99f` (`alpha <= 0.01`, visually complete), immediately releasing `RecentsAnimation` to the third-party launcher with zero lag.

---

## Installation & Usage

1. Download `OplusGestureFix.apk` from [Releases](../../releases) and install it.
   - If you use Dual Apps / Work Profile (e.g., user 11), install for user 0 only:
     ```bash
     adb install --no-incremental --user 0 -r OplusGestureFix.apk
     ```
2. Open **LSPosed / Vector Manager**, enable **OplusGestureFix**, and select scope:
   - **System Launcher** (`com.android.launcher`, user 0)
3. Force-stop / restart `com.android.launcher` (or reboot).

---

## Build from Source

Requires JDK 11+ and Android SDK (`platforms/android-36` + `build-tools`). No Gradle needed:

```bash
chmod +x build.sh
./build.sh
```

Output APK: `build/OplusGestureFix.apk`.

---

## 中文说明

极简 Xposed / LSPosed / Vector 模块，用于彻底修复 **OnePlus / OPPO（ColorOS / OxygenOS）** 在使用第三方桌面（微软桌面、Nova、Niagara 等）+ 原生全面屏手势时，**上滑返回桌面卡顿 ~850 ms 及空白壁纸停滞 500 ms** 的问题，同时**完整保留原厂顺滑的返回动画**。

### 问题根因
1. **第三方桌面分支遗漏弹簧参数 + 约 450 ms 不可见拖尾**：`FallbackSwipeHandler` 未对 `CustomRectFSpringAnim` 调用 `setAnimParamByType(AnimType.SWIPE_TO_HOME)`，导致弹簧使用默认慢速参数（`stiffness=200, damping=1.0, mvc=0.1px`）在窗口淡出不可见后仍空跑 ~500 ms，持续占用 `RecentsAnimation` 输入锁。
2. **不可见多任务视图的 500 ms 翻页等待**：即使返回目标是 `HOME`，`AbsSwipeUpHandler.handleNormalGestureEnd` 仍等待不可见的 `RecentsView` 完成 `PagedView.SNAP_MIN_DURATION = 500` ms 翻页后才置位 `STATE_RECENTS_SCROLLING_FINISHED`，阻塞 `RecentsController.finishInner()`，导致退场动画结束后仍出现空白壁纸停滞。

### 使用方法
1. 从 Releases 下载 `OplusGestureFix.apk` 安装（多开/分身环境建议使用 `adb install --no-incremental --user 0 -r OplusGestureFix.apk` 仅安装到主用户 `0`）。
2. 在 LSPosed / Vector 中启用模块，作用域仅勾选 **系统桌面 (`com.android.launcher`)**。
3. 重启系统桌面进程（或重启手机）即可生效。

---

## License

[MIT](LICENSE)
