package ragini.mobile.theme

import androidx.compose.ui.graphics.Color

/** Pure black, white text, a yellow accent, and saturated blocks for hero cards and charts. */
object RaginiColors {
    // Surfaces — pure black, with near-black cards
    val bg = Color(0xFF000000)
    val card = Color(0xFF0E0E10)
    val cardAlt = Color(0xFF16161A)
    val ink3 = Color(0xFF1F1F24)
    val ink4 = Color(0xFF2A2A31)

    val border = Color(0xFFFFFFFF).copy(alpha = 0.08f)
    val border2 = Color(0xFFFFFFFF).copy(alpha = 0.14f)

    /** Behind dialogs and sheets. */
    val scrim = Color(0xFF000000).copy(alpha = 0.65f)

    // Text — white, stepping down through cool greys
    val paper = Color(0xFFFFFFFF)
    val paper2 = Color(0xFFD6D6DC)
    val paperDim = Color(0xFF9A9AA3)
    val paperMute = Color(0xFF66666F)

    // Accent — yellow; text on it is black
    val accent = Color(0xFFF8E94A)
    val accent2 = Color(0xFFFFF27A)
    val accentDim = Color(0xFF8F8526)
    val accentSoft = Color(0xFFF8E94A).copy(alpha = 0.13f)

    /** Text on an accent-coloured button. */
    val onAccent = Color(0xFF000000)

    // Functional
    /** Mint: paid, ready, online. */
    val good = Color(0xFF6EE7A0)
    val goodSoft = Color(0xFF6EE7A0).copy(alpha = 0.13f)

    /** Coral: dues, errors. */
    val bad = Color(0xFFFF6B7A)
    val badSoft = Color(0xFFFF6B7A).copy(alpha = 0.14f)
    val badBorder = Color(0xFFFF6B7A).copy(alpha = 0.25f)

    /** Lighter coral, readable as text on [badSoft]. */
    val badText = Color(0xFFFF96A1)

    /** Orange: discount, attention. */
    val warn = Color(0xFFFFB454)
    val warnSoft = Color(0xFFFFB454).copy(alpha = 0.13f)

    /** Sky: sent. */
    val info = Color(0xFF6CC4FF)
    val infoSoft = Color(0xFF6CC4FF).copy(alpha = 0.13f)

    // Blocks — solid, saturated fills for hero cards and charts. White or
    // black text sits directly on them.
    val indigo = Color(0xFF3B2FD9)
    val indigoDeep = Color(0xFF2A1FB0)
    val violet = Color(0xFF8C6BFF)
    val mint = Color(0xFF5FCB8B)
    val rose = Color(0xFFF08BA0)

    /** Lighter rose, readable as text on a block. */
    val roseText = Color(0xFFFFB3C1)
}
