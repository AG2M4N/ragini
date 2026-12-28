package ragini.mobile.theme

import androidx.compose.ui.graphics.Color

/** The warm dark "ledger" palette: paper and ink, saffron accent. */
object RaginiColors {
    // Surfaces — warm charcoals
    val bg = Color(0xFF0E0D0B)
    val card = Color(0xFF15140F)
    val cardAlt = Color(0xFF1C1A14)
    val ink3 = Color(0xFF26231B)
    val ink4 = Color(0xFF322E23)

    val border = Color(0xFFF5EEDC).copy(alpha = 0.07f)
    val border2 = Color(0xFFF5EEDC).copy(alpha = 0.12f)

    /** Behind dialogs and sheets. */
    val scrim = Color(0xFF080705).copy(alpha = 0.65f)

    // Text — warm paper whites
    val paper = Color(0xFFF3ECDB)
    val paper2 = Color(0xFFD9D1BD)
    val paperDim = Color(0xFFA59D8A)
    val paperMute = Color(0xFF76705F)

    // Accent — saffron
    val accent = Color(0xFFE6A648)
    val accent2 = Color(0xFFF0BD6E)
    val accentDim = Color(0xFF8A6428)
    val accentSoft = Color(0xFFE6A648).copy(alpha = 0.13f)

    /** Text on an accent-coloured button. */
    val onAccent = Color(0xFF1A1305)

    // Functional — natural pigments
    /** Sage: paid, ready, online. */
    val good = Color(0xFF86B89C)
    val goodSoft = Color(0xFF86B89C).copy(alpha = 0.13f)

    /** Terracotta: dues, errors. */
    val bad = Color(0xFFD8654A)
    val badSoft = Color(0xFFD8654A).copy(alpha = 0.14f)
    val badBorder = Color(0xFFD8654A).copy(alpha = 0.25f)

    /** Lighter terracotta, readable as text on [badSoft]. */
    val badText = Color(0xFFEA8B73)

    /** Mustard: discount, attention. */
    val warn = Color(0xFFD6A851)
    val warnSoft = Color(0xFFD6A851).copy(alpha = 0.13f)

    /** Dusty sky: sent. */
    val info = Color(0xFF7EA7C8)
    val infoSoft = Color(0xFF7EA7C8).copy(alpha = 0.13f)
}
