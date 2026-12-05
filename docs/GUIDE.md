cAmSX3 guide
============

Supported games
---------------

| Game | Title ID |
|---|---|
| Tekken Tag Tournament 2 | TTT2A0000 |
| Tekken Tag Tournament 2 Unlimited | TTT2U0000 |
| Tekken 6 | T6AR00000 |
| Tekken 6: Bloodline Rebellion | T6BR00000 |
| Dragon Ball Zenkai Battle Royale | DBZBR0000 |
| Taiko no Tatsujin | TAIKOGRN0 |
| Mobile Suit Gundam Extreme Vs. Full Boost | EXVSFB000 |
| Dark Escape 4D | DE4D00000 |
| Deadstorm Pirates Special Edition | DPSE00000 |
| Sailor Zombie | SZAKB0000 |
| Razing Storm | RZST00000 |

Setup
-----

1. Install the APK, open it once and install PS3 firmware from the app.
2. Copy each **whole** game folder (`<TITLE ID>/` with `PARAM.SFO`, `USRDIR/` and
   `DONGLE/`) to `Android/data/io.github.psy3d.camsx3/files/config/dev_hdd0/game/`,
   or add it from the app's library.
3. USB keys are copied from each game's `DONGLE/` into `config/usb_keys/<ID>/`.
   TTT2 Unlimited uses TTT2's key; Gundam borrows another game's key.
4. Restart the app after copying games.

Controls (Xbox button names)
----------------------------

- All games: Back = Test, LS click = Coin, RT = Service (gun games: RS click).
- Tekken / DBZ / Taiko / Gundam: normal pad layout. DBZ / Gundam: LB = card.
- Gun games: P1 aims with the left stick, fires LT, starts LB; P2 uses the right
  stick, RT and RB.
- Razing Storm: left stick aims, RT = pedal, X = fire.

Problems
--------

Send `arcade_log.txt` (next to `vfs.yml`) with your report.

Building
--------

Same as ARMSX3, see [README-ARMSX3.md](../README-ARMSX3.md). On Windows,
`android\configure-windows.cmd <sdk> <build dir>` configures the core.
