# One-tap ON for the Speak Type tile (optional, one-off)

The **Speak Type** quick-settings tile can always turn the bubble **off** (handy before opening a banking app such as HSBC, which won't run while it is on).
To let the tile turn it back **on** too, Android needs you to grant Speak Type one extra permission, once, from a Windows PC over USB. It takes about 5 minutes and stays granted until Speak Type is uninstalled (updates keep it).

## 1. On the phone: turn on USB debugging
1. Settings → About phone → tap **Build number** 7 times (on Samsung: About phone → Software information → Build number). Enter your PIN if asked. It says "You are now a developer".
2. Settings → System → **Developer options** (on Samsung: Settings → Developer options) → turn on **USB debugging**.

## 2. On the PC: get Google's adb tool
1. Download **SDK Platform-Tools for Windows**: https://dl.google.com/android/repository/platform-tools-latest-windows.zip (from https://developer.android.com/tools/releases/platform-tools; accept the licence).
2. Right-click the zip → Extract All → e.g. `C:\platform-tools`.
3. Open that folder, click in the address bar, type `cmd` and press Enter. A black command window opens in that folder.

## 3. Connect and grant
1. Plug the phone into the PC with a USB cable. If the phone asks how to use USB, any option is fine.
2. In the command window type:
   ```
   adb devices
   ```
   The phone shows **"Allow USB debugging?"** → tick *Always allow from this computer* → **Allow**. Run `adb devices` again: your phone should be listed as `device`.
3. Now type (or copy from the Speak Type app, "Banking apps" card):
   ```
   adb shell pm grant uk.m0ptn.speaktype android.permission.WRITE_SECURE_SETTINGS
   ```
   No message means it worked.
4. Open Speak Type: the Banking apps card shows **✓ One-tap ON is set up**.

You can unplug the phone and turn **USB debugging** off again; the permission stays.

## Add the tile
Pull down from the top of the screen twice → tap the pencil (Edit) → drag **Speak Type** into your tiles. Tap it to switch the bubble off/on.
