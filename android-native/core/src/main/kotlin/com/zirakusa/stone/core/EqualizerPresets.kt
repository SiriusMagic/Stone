package com.zirakusa.stone.core

/**
 * Stone's own equalizer presets (since 1.9.0), designed for its 10-band engine: bands at 31, 62, 125, 250, 500 Hz,
 * 1, 2, 4, 8 and 16 kHz, each step ±1 = ±1.2 dB (±10 = ±12 dB), peaking filters about one octave wide.
 *
 * Design rules, checked by EqualizerPresetsTest:
 * - Gentle: no band above +6 (+7.2 dB) or below −3, so the limiter rarely has to act and voices stay natural.
 * - Smooth: neighbouring bands differ by 3 steps at most (no comb-like curves).
 * - 31 Hz is never above 62 Hz: phone speakers and most earbuds cannot move air there, and pushing it only
 *   eats headroom. The weight goes to 62–125 Hz instead.
 * - Every preset has a reason, written next to it, and none repeats another.
 * The values are Stone's own; docs/ECUALIZADOR.md explains each one.
 */
object EqualizerPresets {
    data class Preset(val key: String, val name: String, val values: List<Int>)

    val all: List<Preset> = listOf(
        // Flat: the file as it is.
        Preset("normal", "Normal", List(10) { 0 }),
        // Body under 125 Hz centred on 62 Hz (the kick and bass fundamentals), clean above 500 Hz.
        Preset("bass", "Aumento de graves", listOf(4, 6, 5, 3, 1, 0, 0, 0, 0, 0)),
        // Speech: less boom (31-125 Hz), presence at 1-4 kHz where consonants live, no hiss at 16 kHz.
        Preset("voice", "Aumento de voz", listOf(-3, -2, -1, 0, 1, 3, 4, 3, 1, 0)),
        // Air: a rising shelf from 2 kHz; 500 Hz slightly down so the top does not sound thin.
        Preset("treble", "Aumento de agudos", listOf(0, 0, 0, 0, -1, 0, 1, 3, 4, 4)),
        // Pop: a light lift in the bass and a forward vocal (1-4 kHz), slight dip at 500 Hz against muddiness.
        Preset("pop", "Pop", listOf(1, 2, 1, 0, -1, 1, 2, 2, 1, 1)),
        // Hip-hop: sub and kick (31-62 Hz) first, low mids scooped so the rap stays clear.
        Preset("hiphop", "HipHop", listOf(5, 6, 3, 0, -2, -1, 1, 2, 1, 1)),
        // Rock: punch at 62 Hz, less box at 250-500 Hz, guitar bite at 2-8 kHz.
        Preset("rock", "Rock", listOf(3, 4, 2, -1, -2, 0, 2, 3, 3, 2)),
        // Electronic: deep low end and sparkle on top (8-16 kHz), the middle left almost flat.
        Preset("electronic", "Electrónica", listOf(5, 6, 3, 0, -1, -1, 0, 2, 4, 4)),
        // Metal: tight bass (62 Hz, not 31), a deeper scoop at 500 Hz and crunch at 2-4 kHz.
        Preset("metal", "Heavy metal", listOf(2, 4, 2, -1, -3, 0, 3, 4, 2, 1)),
        // R&B: warm, round low end up to 125 Hz and a soft, smooth top.
        Preset("rnb", "R&B", listOf(4, 5, 4, 1, -1, 0, 1, 1, 2, 2)),
        // Folk: little sub, warmth at 250 Hz (wood of the guitar) and the pick and voice at 2-4 kHz.
        Preset("folk", "Folk", listOf(-1, 0, 1, 2, 1, 1, 2, 2, 1, 1)),
        // Dance: kick at 62 Hz, open hi-hats at 8 kHz, a steady middle.
        Preset("dance", "Baile", listOf(4, 5, 3, 0, -1, 0, 1, 2, 3, 2)),
        // Jazz: upright bass a little warmer, brushes and cymbals with air, 1 kHz relaxed.
        Preset("jazz", "Jazz", listOf(2, 2, 1, 1, 0, -1, 0, 1, 2, 3)),
        // Classical: almost flat; a touch of hall warmth and of air, never a pushed middle.
        Preset("classical", "Clásico", listOf(1, 1, 1, 0, 0, 0, 0, 1, 1, 2)),
        // Latin: bass and percussion (62 Hz), bright brass and güiro at 2-8 kHz.
        Preset("latin", "Latín", listOf(3, 4, 2, 0, -1, 0, 2, 2, 2, 1)),
    )

    fun byKey(key: String): Preset? = all.firstOrNull { it.key == key }
    fun values(key: String): List<Int> = byKey(key)?.values ?: List(10) { 0 }
}
