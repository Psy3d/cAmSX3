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

All versions of the cAm romset are supported. No games are included: you bring your own.

Setup
-----

1. Install the APK and open it. The app downloads the PS3 firmware from Sony on first run.
2. Copy each **whole** game folder (`<TITLE ID>/` with everything in it) to your device and add
   the folder from the app's library.
3. If your game folder has a `DONGLE/` folder, keep it. The game's USB key is read from there.
4. Click the right stick (R3) on the LED wall to rescan after copying games. Y switches between
   the LED wall and the arcade hall.
5. After the first setup, let the PS3 firmware finish compiling (a few minutes). Until then the
   games show no images. If they still don't show after that, restart cAmSX3.

The first boot of each game compiles for a few minutes and the screen may stay black.
Later boots are fast.

Controls (Xbox button names)
----------------------------

- All games: Back = Test, LS click = Coin, RS click = Service (not in the gun games).
- Outside the Tekkens, TEST can work like a switch. If EXIT brings you back into the TEST menu,
  press Back once more and choose EXIT again.
- Tekken: D-pad, X/Y/A/B = 1/2/3/4, RB = 5, Start.
- Dragon Ball: D-pad, X/Y/A/B/RB = 1-5, LB = card, Start.
- Taiko: X / A = Don, LB / RB = Ka, Start, D-pad for menus.
- Gundam: D-pad lever, X shoot, Y melee, RB jump, A search, B costume, LB card, Start.
- Dark Escape, Deadstorm, Sailor Zombie: P1 aims with the left stick, fires LT, starts LB.
  P2 uses the right stick, RT and RB. If Deadstorm asks for the wheel, spin the aim stick in circles.
- Razing Storm: left stick aims, RT = fire, LT = pedal (hold = attack, release = cover),
  Start = 1P start.
- Tekken, Dragon Ball, Gundam and Taiko: the left stick works like the D-pad.
- Two players: connect a second controller. In Dark Escape, Deadstorm and Sailor Zombie it
  becomes player 2's gun, with the same layout as player 1's.
- Touch only, no controller: the on-screen sticks are off by default. The gun games aim with
  them, so switch them on under Controls > On-screen controls.
- The Tekkens ask for coins. For free play, switch it on in the game's TEST menu.
- Settings → Arcade Controls lets you pick your own button for each action, per game.

Extras
------

- **Auto Fire (gun games):** press Back on the home screen, or click the right stick in
  game, to switch it on or off. The choice is saved per game.
- **Card name (Dragon Ball, Gundam):** press Back on the home screen to set the name on
  your card. It's applied at boot as a patch; your game files are never changed.

Problems
--------

Send `ARMSX3.log` with your report. It is in
`Android/data/io.github.psy3d.camsx3/files/cache/`. Copy it before starting another game.

On Snapdragon devices, Gundam and Deadstorm Pirates SE can glitch on some Turnip drivers.
Switch to the system driver, or use a Qualcomm driver that matches your device.

Building
--------

Same as ARMSX3, see [README-ARMSX3.md](../README-ARMSX3.md). On Windows,
`android\configure-windows.cmd <sdk> <build dir>` configures the core.
