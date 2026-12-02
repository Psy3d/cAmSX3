cAmSX3
======

<img src="docs/cAmSX3-icon.png" alt="cAmSX3" width="160" align="right">

**cAmSX3** is an Android emulator for the Namco System 357 / 369 arcade games
(the "cAm" set), built on [ARMSX3](https://github.com/ARMSX2/ARMSX3), the Android
port of [RPCS3](https://github.com/RPCS3/rpcs3).

"cAm" stands for "Clone Arcade Machine". The project was made by
Psy3d together with Claude.

It takes ARMSX3 as it is (current RPCS3 core, Android front end, Vulkan on Adreno,
custom GPU drivers, controller rumble) and adds what the arcade games need on a
phone or handheld.

Supported games
---------------

| Game | Title ID | Type |
|---|---|---|
| Tekken Tag Tournament 2 | TTT2A0000 | Fighting |
| Tekken Tag Tournament 2 Unlimited | TTT2U0000 | Fighting |
| Tekken 6 | T6AR00000 | Fighting |
| Tekken 6: Bloodline Rebellion | T6BR00000 | Fighting |
| Dragon Ball Zenkai Battle Royale | DBZBR0000 | Fighting |
| Taiko no Tatsujin | TAIKOGRN0 | Pad |
| Mobile Suit Gundam Extreme Vs. Full Boost | EXVSFB000 | Lever |
| Dark Escape 4D | DE4D00000 | Light gun |
| Deadstorm Pirates Special Edition | DPSE00000 | Light gun |
| Sailor Zombie | SZAKB0000 | Light gun |
| Razing Storm | RZST00000 | Light gun |

What cAmSX3 adds to ARMSX3
--------------------------

- **Arcade settings built in.** On start the app installs the USB key list (`vfs.yml`),
  the I/O board buttons (`usio.yml`, plus Razing Storm's own `usio_RZST00000.yml`),
  one config per game (`custom_configs/config_<ID>.yml`: I/O board mode, console
  PSID, precompilation) and the I/O board's operator settings. Files it replaces are
  kept as `<name>.bak-before-arcade`.
- **Light guns on one controller.** In "Shooter Games" mode the I/O board's players 3
  and 4 both read the controller: P1 aims with the left stick, P2 with the right.
  Gun recoil sent to pad slots 3/4 reaches the controller's rumble motors.
- **USB keys that work on Android.** Keys are folders (`config/usb_keys/<ID>/`, or a
  game's own `DONGLE/` folder, wherever the game is stored). Missing folders are
  created, the emulated keys and I/O board keep working when libusb can't start, and
  the attach timing is fixed so Tekken 6 / Bloodline Rebellion stop reporting
  "USB KEY ERROR : NOT FOUND" (including the boot-argument fix when the key check
  loses its race).
- **Per-game I/O board mode only.** A light-gun game's mode never leaks into the
  global config, so a fighting game can't boot with gun buttons.
- **Gundam lever.** The left stick works as the arcade lever, R3 also presses R2.
- **`arcade_log.txt`** next to `vfs.yml`: which keys were found and plugged in,
  which I/O board mode and button file each game used, and which key files a game
  failed to read. Send this file when reporting a problem.

Setup
-----

1. Install the APK and open it once. Install PS3 firmware from the app (not included).
2. Copy each game folder (`<TITLE ID>/` with `PARAM.SFO`, `USRDIR/` and `DONGLE/`) to
   `Android/data/io.github.psy3d.camsx3/files/config/dev_hdd0/game/`, or add it
   from the app's library. Copy the **whole** folder including `DONGLE/`.
3. USB keys: on start the app copies each game's `DONGLE/` into
   `config/usb_keys/<ID>/`. Two games need a key from another game:
   - TTT2 Unlimited uses TTT2's key: put TTT2's `DONGLE/` contents into
     `config/usb_keys/TTT2A0000/`.
   - Gundam borrows one of the other keys, so install it together with another game.
4. Restart the app after copying games.

Controls (controller, Xbox button names)
----------------------------------------

Pick the **Xbox** controller profile in the app, not a handheld's own profile.

- All games: Back = Test (operator menu), LS click = Coin, RT = Service
  (gun games: RS click).
- Tekken / DBZ / Taiko / Gundam: normal pad layout, Start = Start.
  DBZ / Gundam: LB = card.
- Dark Escape, Deadstorm, Sailor Zombie: P1 aims with the left stick, fires LT,
  starts LB; P2 aims with the right stick, fires RT, starts RB.
- Razing Storm: left stick aims, RT = pedal, Start = 1P Start, X = fire.

Building
--------

Same as ARMSX3, see [README-ARMSX3.md](README-ARMSX3.md). On Windows,
`android\configure-windows.cmd <sdk> <build dir>` configures the core (it builds
FFmpeg with `android/build-ffmpeg-windows.sh` through Git for Windows' bash), then
`ninja -C <build dir> android/libarmsx3-core.so`, strip it into
`android/armsx3-ui/app/src/main/jniLibs/arm64-v8a/`, and
`gradlew :app:assembleGithubRelease` in `android/armsx3-ui`.

Legal
-----

cAmSX3 includes **no** games, firmware, BIOS files, USB key / dongle images or
other copyrighted data from Sony or Bandai Namco. Use your own legally obtained
copies.

cAmSX3 is not affiliated with, endorsed by or sponsored by Sony Interactive
Entertainment or Bandai Namco. Product names are trademarks of their owners, used
here only to say what cAmSX3 is compatible with.

Credits
-------

- **Psy3d**: project lead, testing on real hardware, arcade setup.
- **Claude**: emulator and app changes.
- **ARMSX3** and its contributors: the Android port this is built on.
- **RPCS3** and its contributors: the PS3 emulator at its core, including the USIO
  "Shooter Games" mode and light-gun support.

License
-------

GPL-2.0-only, the same as RPCS3 and ARMSX3. See [LICENSE](LICENSE). Some files may be
licensed differently, check the file headers.
