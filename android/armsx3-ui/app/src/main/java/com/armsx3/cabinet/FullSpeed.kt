package com.armsx3.cabinet

/**
 * What full speed is for the running game, 60 or 30, told from half-second FPS samples.
 *
 * A game made for 30 sits right on 30. One that only drops there wanders, so 30 has to hold for 10
 * seconds to count, or 20 for a game that has held 60 before (60 in the menus, 30 in play, like
 * MotorStorm). Such a game is only remembered after a full minute, as a struggling one can lock to
 * every second frame for a while. Anything clearly above 30 makes it 60 again at once.
 *
 * [known30]: this game was found to be a 30 one before. [onFound30] saves that.
 */
class FullSpeed(private var known30: Boolean, private val onFound30: () -> Unit = {}) {
    var fps = if (known30) 30f else 60f
        private set
    private var at30 = 0
    private var at60 = 0
    private var above = 0
    private var held60 = false

    fun add(sample: Float) {
        // Loading, or the first sample.
        if (sample < 1f) return
        at60 = if (sample >= 57f) at60 + 1 else 0
        if (at60 >= 20) held60 = true
        // One sample off (a hitch) does not start the count over, only sets it back.
        at30 = if (sample in 27.5f..32.5f) at30 + 1 else (at30 - 5).coerceAtLeast(0)
        above = if (sample > 36f) above + 1 else 0
        if (above >= 3) {
            fps = 60f
            at30 = 0
        } else if (at30 >= (if (held60 && !known30) 40 else 20)) {
            fps = 30f
            if (!known30 && (!held60 || at30 >= 120)) {
                known30 = true
                onFound30()
            }
        }
    }
}
