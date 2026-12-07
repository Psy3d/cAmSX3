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

1. Install the APK and open it. The app downloads the PS3 firmware from Sony on first run.
2. Copy each **whole** game folder (`<TITLE ID>/` with `PARAM.SFO`, `USRDIR/` and
   `DONGLE/`) to your device and add the folder from the app's library.
3. Keep each game's `DONGLE/` folder: the game's USB key is read from there.
4. Press Y on the home screen to rescan after copying games.

The first boot of each game compiles for a few minutes and the screen may stay black.
Later boots are fast.

Controls (Xbox button names)
----------------------------

- All games: Back = Test, LS click = Coin, RS click = Service (not in the gun games).
- Tekken: D-pad, X/Y/A/B = 1/2/3/4, RB = 5, Start.
- Dragon Ball: D-pad, X/Y/A/B/RB = 1-5, LB = card, Start.
- Taiko: X / A = Don, LB / RB = Ka, Start, D-pad for menus.
- Gundam: D-pad lever, X shoot, Y melee, RB jump, A search, B costume, LB card, Start.
- Dark Escape, Deadstorm, Sailor Zombie: P1 aims with the left stick, fires LT, starts LB.
  P2 uses the right stick, RT and RB. Deadstorm's wheel: spin the aim stick in circles.
- Razing Storm: left stick aims, RT = fire, LT = pedal (hold = attack, release = cover),
  Start = 1P start.
- Settings → Arcade Controls lets you pick your own button for each action, per game.

Extras
------

- **Always fire (gun games):** press Back on the home screen, or click the right stick in
  game, to switch it on or off. The choice is saved per game.
- **Card name (Dragon Ball, Gundam):** press Select on the home screen to set the name on
  your card. It's applied at boot as a patch; your game files are never changed.

Problems
--------

Send `arcade_log.txt` (next to `vfs.yml`) with your report.

Building
--------

Same as ARMSX3, see [README-ARMSX3.md](../README-ARMSX3.md). On Windows,
`android\configure-windows.cmd <sdk> <build dir>` configures the core.
