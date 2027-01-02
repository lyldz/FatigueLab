package com.fatiguelab.app.ui

/**
 * Aşama 5 ekran geçiş süreleri. OLED koyu temada akıcı his için tüm
 * geçişler 300 ms sınırının altında tutulur.
 */
object NavigationTransitions {
    const val DURATION_MS: Int = 220
    const val EXIT_MS: Int = 180
    const val MAX_ALLOWED_MS: Int = 300
}
