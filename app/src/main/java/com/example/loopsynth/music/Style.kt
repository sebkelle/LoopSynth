package com.example.loopsynth.music

/**
 * Stil eines Grooves. Muster haben 16 Zeichen, eines je 16tel:
 * `X` betont, `x` normal, `o` leise, `O` lange offen, `.` Pause.
 *
 * @param bpm Tempo, aus dem 🎲 wählt.
 * @param variants Klänge, die zum Stil passen.
 * @param fills Snare-Muster für den letzten Takt.
 * @param chordChance Wie oft das Pad Akkorde spielt.
 * @param chordBars Ein Akkord je Takt statt je Takthälfte, wenn der Loop lang genug ist.
 */
enum class Style(
    val label: String,
    val symbol: String,
    internal val bpm: IntRange,
    internal val swing: Swing,
    internal val variants: Map<Track, Int>,
    internal val kicks: List<String>,
    internal val snares: List<String>,
    internal val hats: List<String>,
    internal val fills: List<String>,
    internal val basses: List<String>,
    internal val melodies: List<String>,
    internal val chordChance: Float,
    internal val chordBars: Boolean
) {
    HOUSE(
        "House", "🕺", 118..126, Swing.OFF,
        mapOf(Track.KICK to 0, Track.SNARE to 2, Track.HIHAT to 0, Track.BASS to 0, Track.SYNTH to 0, Track.MARIMBA to 0, Track.PAD to 1),
        kicks = listOf("X...X...X...X...", "X...X...X...X..o", "X...X..oX...X..."),
        snares = listOf("....x.......x...", "....x..o....x...", "....x.......x.o."),
        hats = listOf("..O...O...O...O.", "x.O.x.O.x.O.x.O.", "o.Oxo.Oxo.Oxo.Ox", "..O...O...O..xO."),
        fills = listOf("....x.......xoxo", "....x..o..o.x.xx", "....x.......x..x"),
        basses = listOf("..x...x...x...x.", "x..x..x.x..x..x.", "..x..xx...x..xx.", "x..x...xx..x..x."),
        melodies = listOf("x..x..x.........", "x.x..x......x...", "..x..x..x..x....", "x..x....x..x..x.", "x.....x..x..x..."),
        chordChance = 0.65f, chordBars = false
    ),
    HIP_HOP(
        "Hip-Hop", "🎧", 84..96, Swing.LIGHT,
        mapOf(Track.KICK to 1, Track.SNARE to 1, Track.HIHAT to 1, Track.BASS to 2, Track.SYNTH to 1, Track.MARIMBA to 2, Track.PAD to 0),
        kicks = listOf("X......x..X.....", "X..x......X..x..", "X.....x.X.x.....", "X......x.xX....."),
        snares = listOf("....X.......X...", "....X..o.o..X...", "....X..o....X..o"),
        hats = listOf("x.o.x.o.x.o.x.o.", "x.xox.x.x.xox.O.", "x.x.x.xxx.x.x.O.", "xoxoxoxoxoxoxxxx"),
        fills = listOf("....X..o....X.xx", "....X..o.oo.X..x", "....X.......XoxX"),
        basses = listOf("K", "K.............x.", "K"),
        melodies = listOf("x...x.x.........", "x.....x.x.......", "....x.x.x..x....", "x..x..x.....x.x.", "x.x...x...x....."),
        chordChance = 0.55f, chordBars = true
    ),
    LO_FI(
        "Lo-Fi", "☕", 70..84, Swing.STRONG,
        mapOf(Track.KICK to 2, Track.SNARE to 0, Track.HIHAT to 2, Track.BASS to 0, Track.SYNTH to 1, Track.MARIMBA to 1, Track.PAD to 2),
        kicks = listOf("X......x..x.....", "X.........x.....", "X..x....x.x.....", "X......xx......."),
        snares = listOf("....x.......x...", "....x.......x..o", "....x..o....x..."),
        hats = listOf("x.o.x.o.x.o.x.o.", "o.x.o.x.o.x.o.x.", "x.o.x.oox.o.x.o."),
        fills = listOf("....x.......x.oo", "....x..o.o..x...", "....x.....o.x..o"),
        basses = listOf("x.......x.....o.", "x.....o.x.......", "x..o....x....o..", "x.........x..o.."),
        melodies = listOf("x.....x...x.....", "..x...x...x.x...", "x..x......x.....", "x.x...x.........", "......x.x...x..."),
        chordChance = 0.95f, chordBars = true
    ),
    TECHNO(
        "Techno", "⚡", 128..138, Swing.OFF,
        mapOf(Track.KICK to 1, Track.SNARE to 2, Track.HIHAT to 0, Track.BASS to 1, Track.SYNTH to 0, Track.MARIMBA to 2, Track.PAD to 2),
        kicks = listOf("X...X...X...X...", "X...X...X...X..x", "X...X...X..xX..."),
        snares = listOf("....x.......x...", "............x...", "....o..o....x..o", ".......o....x..."),
        hats = listOf("..O...O...O...O.", "ooxoooxoooxoooxo", "..x...x...x...xx", "x.Oxx.Oxx.Oxx.Ox"),
        fills = listOf("....x.....x.x.xx", "....x...o.o.xxxx", "....x.......xoxo"),
        basses = listOf(".xox.xox.xox.xox", "..x...x...x...x.", "..xx..xx..xx..xx", ".x.xx.x..x.xx.x."),
        melodies = listOf("x..x..x..x..x...", "x.x...x.x.......", "x..x..x.x..x..x.", "x.......x..x....", "..x...x...x..x.."),
        chordChance = 0.35f, chordBars = true
    );

    companion object {
        /** Stil, der am ehesten zu einem Tempo passt. */
        fun forBpm(bpm: Int): Style = when {
            bpm < 85 -> LO_FI
            bpm < 105 -> HIP_HOP
            bpm < 127 -> HOUSE
            else -> TECHNO
        }
    }
}
