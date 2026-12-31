# cAmSX3 developer guide

cAmSX3 is ARMSX3 (RPCS3 for Android) set up for the 11 Namco System 3xx arcade games. This file is for
whoever works on it next, human or model. For project rules and quick commands, see `CLAUDE.md` in the
working folder. For the current state and open items, see `projects\cAmSX3\NEXT_SESSION.md` in
`E:\ClaudeAndroidToolBox`.

## The games
| Title ID  | Game | Control type |
|-----------|------|--------------|
| DE4D00000 | Dark Escape 4D | gun |
| DPSE00000 | Deadstorm Pirates SE | gun + wheel |
| RZST00000 | Razing Storm | gun + pedal |
| SZAKB0000 | Sailor Zombie (AKB48) | gun |
| T6AR00000 / T6BR00000 | Tekken 6 / BR | fighter |
| TTT2A0000 / TTT2U0000 | Tekken Tag 2 / Unlimited | fighter |
| DBZBR0000 | DBZ Zenkai Battle | fighter |
| EXVSFB000 | Gundam Extreme VS Full Boost | versus |
| TAIKOGRN0 | Taiko no Tatsujin | rhythm |

What the home screen calls each game ("Arcade Gun") lives in `CamGames` (CabinetHome.kt).

- The folder name matches the PARAM.SFO TITLE_ID, which becomes `GameInfo.serial`.
- On the Odin 3 the games sit in `/storage/emulated/0/Roms/Namco System 3xx/`.
- The config dir is `/storage/emulated/0/Android/data/io.github.psy3d.camsx3/files/config/`. It holds
  `games.yml` and `dev_hdd1/caches`. Arcade log lines are in `files/cache/ARMSX3.log` (channel "Arcade").

## Code map (paths under `android/armsx3-ui/app/src/main/java/`)
### cAmSX3's own code: `com/armsx3/`
- `cabinet/CabinetHome.kt` is the home screen.
  - `CamRed`.
  - `CamGames`: the title-ID table and each game's kind.
  - `CabinetState`: pad navigation, with Namco Arcade and PS3 sections.
  - The composable `CabinetHome`.
- `cabinet/GlassStage.kt` lays out the LED wall home screen (0.0.5, rounded glass): logo and tabs, title, touch, hints.
  The screen is always 457 (wide) or 480 (4:3) units high, through its own `LocalDensity`.
- `cabinet/GlassWall.kt` draws it: `GlassPlan` (the wide and 4:3 numbers), `glassRack` (where each capsule stands) and
  one AGSL shader, `GLASS`, for the LED wall, the glass capsules and the floor. At rest the picture is cached and only
  the glint is drawn; while moving it is drawn at a lower resolution.
  - AGSL limits: array indexes must be constants or loop counters, no `#define`, and the program size counts loops
    unrolled. "Program is too large" means a loop has to go: smoothing is four blended passes, not a loop.
- `cabinet/CabinetStage.kt` keeps the parts the menus and the arcade hall share: `LEAN` (the slant), `Panel`, `slab`,
  `swipeGames`.
- `app/src/shots/.../CabinetShots.kt` and `GlassShots.kt` draw the home and menu to PNG on the PC, no device needed
  (opt-in: see the `camsx3.shots` block at the end of `app/build.gradle.kts`).
- `cabinet/Hud.kt` is the performance HUD.
  - The `Hud` object holds the preset, corner and background prefs (`camsx3.hud.*`).
  - `HwStats` reads `/proc/stat`, kgsl and the thermal zones.
  - `CamHud()` is drawn from `WindowImpl.kt`.
- `cabinet/HwProbe.kt` logs which hardware files are readable (logcat tag `cAmSX3Hw`).
- `FirmwareDownload.kt` downloads PS3 firmware 4.93 from Sony, checks its SHA-256, and falls back to the
  Akamai edge with a Host header. It's used by `OnboardingViewModel`.
- `ArcadePack.kt` handles the arcade asset pack. Bump `VERSION` whenever a file under `assets/arcade/`
  changes. It also provides `prepareBoardBackup()`, the per-game `usiobackup.bin` swap.
  - A bundled `assets/arcade/backups/<ID>.bin` must carry that game's own header (DE4D: "DES100-…").
    A wrong header makes the game re-format the board to defaults.
- `ArcadeControls.kt` and `ui/settings/ArcadeControlsTab.kt` hold the player's button choices for each cAm game.
  At boot, `apply()` writes `config/usio_<ID>.yml`, which the core prefers over `usio.yml`.
- `ui/xmb/XmbMode.enabled` is the App-settings toggle, OFF by default. It hides the drawer row.
- Save states are refused for cAm games (`Rpcs3Bridge.camRunning()`), and the pause menu hides the saves card.
- **Core change since the stable tag:** `rpcs3/Emu/Io/usio.cpp` bounds-checks response reads (the stale static
  `response_seek` crashed Dark Escape at boot).
- `Rpcs3Bridge.kt` is the boot and shutdown bridge into the core. `boot()` calls the ArcadePack hooks.
- `PlayerName.kt` + `cabinet/PlayerNameDialog.kt`: the built-in card's player name for DBZ and Gundam (Select on
  the cabinet, or tap "Back Set card name"). It does on the device what our PC tool `CHANGE_PLAYER_NAME\set_player_name.py`
  does. It needs the card build of the game file (DBZ `USRDIR/26.01/game.self`, Gundam
  `USRDIR/GEF/patch_21_02/GAME.SELF`) and refuses anything else (MD5 with the name region zeroed).
  - Since 0.0.3 (ARMSX3 1.8.2's version): the recipes are in `assets/arcade/card_names.json`, offsets and
    adjustments only, **no game bytes** (shipping game code in the APK is a legal risk). The name bytes are rebuilt
    from the player's own game file. `tools/arcade/make_card_name_recipes.py` makes the recipe from the output of
    `tools/camsx3/gen_player_names.py`, which must never be committed or put in the APK again (the old
    `player_names.json`). Game files are never written; the name goes in as a patch (`filesDir/card_names/<ID>.yml`).
  - Both cAm romsets work: 2.0 and 3.0 hold different builds of both game files, so `card_names.json` has one recipe
    per romset, picked by the file's MD5. The 3.0 patch is `<ID>-3.0.yml`. `PlayerName.refresh` makes the missing one
    when the player swaps romsets. To rebuild the recipes: run `gen_player_names.py` on each set's game folder
    (3.0 goes through `build_name_v3.py`), then `make_card_name_recipes.py <out> 2.0=<file> 3.0=<file>`.
  - Check against the PC tools: `CardNameCheck.kt` in `app/src/shots` (opt-in like `CabinetShots`).

### ARMSX3 UI: `com/armsx2/`, slimmed and re-themed, not rewritten
- `ui/theme/Theme.kt` has `ThemeMode.Cabinet`, `NamcoRed` and the one-time migration to Cabinet.
- `ui/theme/Type.kt` sets `RussoOne` for display, headline, title and label styles. Body text stays on the system
  font. All weights map to the one file, so there's no fake bold.
- `ui/common/ArmsComponents.kt`: `ArmsLogo` draws the flat app icon (`drawable-nodpi/ic_camsx3_icon.png`) and the
  red/white wordmark. It's used by the drawer header.
- Branding rule (user): cAmSX3 is "ALL ARMSX3 plus our own sauce for the cAm games". UI text says cAmSX3, but
  always keep the credit to ARMSX3 and RPCS3 (About, the XMB ARMSX3 column, the "ARMSX3 Textured" skin, licences).
- `navigation/AppNavigation.kt` shows CabinetHome. The pref `camsx3.classicHome` switches back to the
  old library.
- `ui/home/HomeScreen.kt` has `HomeInputController`. When `cabinet = true`, the pad goes to `CabinetState`.
- `ui/emulation/EmulationMenuScreen.kt` is the pause menu.
  - For arcade games, the disc and portal rows are hidden.
  - The HUD rows sit in `OnScreenCard`.
- `ui/touch/TouchControlsOverlay.kt` hides the touch pad when a gamepad is connected.
- `runtime/MainActivityRuntime.kt` loads the driver and sets `Hud.driverLabel`. Prefs live in
  `getSharedPreferences("ARMSX2")`.
- `i18n/I18n.kt` holds the English strings (`str("key")`).

### Assets: `android/armsx3-ui/app/src/main/assets/arcade/`
- `config/custom_configs/config_<ID>.yml` holds the per-game core settings.
- The USIO button maps are `usio.yml`, `usio_RZST00000.yml` and `usio_TAIKOGRN0.yml`.
- `backups/<ID>.bin` is a game's default I/O board backup (service-menu settings).

### Core changes (C++; touch only when the user asks)
- `rpcs3/Emu/RSX/RSXFIFO.cpp`: the 1.7.6 "parked JUMP" rule is off. It froze TTT2.
- `rpcs3/Emu/Cell/lv2/sys_game.cpp`: the watchdog is stretched.
- `rpcs3/Emu/Cell/Modules/cellPad.cpp`: gun recoil is held for 150 ms, plus rumble diagnostics.
- `rpcs3/Emu/Io/usio_config.h`: extra "<name> 2/3" bindings.
- `android/src/armsx3-core.cpp`: pads 3 and 4 count as connected in Shooter mode, plus `getPadRumble`.

- `rpcs3/Emu/Cell/SPUThread.cpp`, `spu_jobchain_park`: the **System 3xx Idle Fix**. SPUs whose SPURS job chain is empty stand on a
  "jump to self" command and circled it about 2 million times a second, stopping every PPU thread as they went. They now sleep in
  short steps until the command, the chain or the SPURS line changes, for at most 0.5 ms. Longer waits (2 ms) cost frames.
- `rpcs3/Emu/RSX/VK/VKGSRender.cpp`: `ARMSX3_SPARE_QUEUE=0` turns off uploads on Turnip's second queue.
- `android/configure-windows.cmd`: ThinLTO is on; `USE_LTO=OFF` turns it off. An existing build dir must be reconfigured.

## Testing on the device
- Frame rates: `projects\cAmSX3\bench\bench.sh` plays the same Tekken 6 BR fight with any core switch (`files/driver_env.txt`) and stops at 95 C. Attract mode is a video: never measure it.
- Core switches we added or changed (driver_env.txt): `ARMSX3_SPU_INSERT_SELECT=1` turns insert-select on (off here, which suits the cAm games best on Snapdragon). `ARMSX3_SPU_TRUST=1` turns SPU code trust on. `CAMSX3_FIFO_SLEEP=0`, `CAMSX3_SPU_DIRECT=0`, `CAMSX3_JIT_TAIL=0` and `CAMSX3_JIT_ALIGN=0` go back to the older behaviour. `CAMSX3_SPU_LIGHT=<1|2|4|8 added up>` tries lighter SPU locks (off; hotter, replaced by the Idle Fix). `CAMSX3_IDLE_FIX=0` turns the System 3xx Idle Fix off (default 2, plain sleeps; 1, 3 and 4 are other ways to wait), with `CAMSX3_IDLE_SPIN_US`, `CAMSX3_IDLE_SLICE_US` and `CAMSX3_IDLE_MAX_US` (5, 30, 500). When ARMSX3 is merged again, check the first one is still off. Core use: `CAMSX3_PIN=0/1` overrides Thread Scheduler (default now RPCS3 Scheduler), `CAMSX3_COMPILE_COOL=0/1` keeps compiling off the fastest core, `CAMSX3_KEEP_BOOST=0/1` lets PPU threads keep their raised priority while long `writer_lock` waits take over 90 ms a second (`update_keep_boost`, vm.cpp); the last one is off by itself on chips without slow cores until tested there. Chips without slow cores (Snapdragon 8 Elite): compiling and, since 12-25, the game threads stay off the prime cores (`get_cool_cores`, Thread.cpp): Tekken fights about 10 C cooler at the same fps. `CAMSX3_CORES=<hex mask>` picks other cores for the PPU, SPU and RSX threads, `0` = the old placement; `CAMSX3_SPU_CORES` = SPU threads only. `CAMSX3_PPU_NICE=-8` raises the PPU threads always (hotter in T6BR). `CAMSX3_USLEEP_WHY=1` logs every 10 s which game threads sleep in sys_timer_usleep, for how long, and prints the game code around each such place once. `CAMSX3_SEMA_WHY=1` logs every 10 s which semaphores the RSX thread waits on and what the game's threads do meanwhile. `CAMSX3_WLOCK_WHY=<n>` with `CAMSX3_WLOCK_WHY_AFTER=<s>` logs what the main thread was doing in n long waits.
- Start a game without input: `am start -n io.github.psy3d.camsx3/com.armsx2.BootSplashActivity --es title_id T6BR00000`.
1. Run `build-camsx3.cmd apk`, then `adb install -r projects\cAmSX3\cAmSX3-latest.apk`.
2. Launch with `adb shell monkey -p io.github.psy3d.camsx3 -c android.intent.category.LAUNCHER 1`.
3. In the cabinet:
   - `KEYCODE_BUTTON_A` boots the selected game, and D-pad left/right moves the selection.
   - In a game, `KEYCODE_BACK` opens and closes the pause menu.
4. Take screenshots with `screencap` on the device and `adb pull` them. Pin the regression baseline with
   the tag `camsx3-stable-2026-12-04`.
5. The app is a release build. `run-as` doesn't work, so change prefs through the UI.

## Known quirks
- On the Odin 3, kgsl `gpubusy` stays frozen while a game runs. The HUD shows the GPU clock instead.
- The Odin 3's vibrator HAL drops repeating effects after 5 s. The rumble pump re-sends every 3 s.
- Dark Escape still starts in 3D with the bundled 3D-off board backup. This is parked; see NEXT_SESSION.
