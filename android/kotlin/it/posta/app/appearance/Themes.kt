package it.posta.app

/** A theme: starts from the light or the dark one of `Colors` and changes only the listed colours. */
internal class Theme(val label: String, val night: Boolean, val palette: Map<String, Long> = emptyMap())

/**
 * The same themes as web/src/appearance/themes.ts, with the colours of [data-theme] in web/src/styles/themes.css.
 * "system" follows the phone and is not here.
 */
internal object Themes {
    val ALL =
        linkedMapOf(
            "light" to Theme("Chiaro", false),
            "white" to
                Theme(
                    "Bianco",
                    false,
                    mapOf(
                        "fondo" to 0xFFFFFFFF,
                        "superficie" to 0xFFFFFFFF,
                        "superficie2" to 0xFFF6F6F8,
                        "bordo" to 0xFFECECF0,
                        "foglioGrigio" to 0xFFFFFFFF,
                        "foglio" to 0xFFFFFFFF,
                        "vetro" to 0xFFFFFFFF,
                    ),
                ),
            "sepia" to
                Theme(
                    "Seppia",
                    false,
                    mapOf(
                        "fondo" to 0xFFEFE6D3,
                        "superficie" to 0xFFFBF5E6,
                        "superficie2" to 0xFFF3EAD6,
                        "bordo" to 0xFFE4D8BE,
                        "bordoForte" to 0xFFCBBB98,
                        "testo" to 0xFF33291A,
                        "testo2" to 0xFF57482F,
                        "tenue" to 0xFF75654A,
                        "accento" to 0xFF8A5A1C,
                        "persona" to 0xFF8A5A1C,
                        "pieno" to 0xFF8A5A1C,
                        "foglioGrigio" to 0xFFEFE6D3,
                        "foglio" to 0xFFFBF5E6,
                        "vetro" to 0xFFFBF5E6,
                    ),
                ),
            "dark" to Theme("Scuro", true),
            "amoled" to
                Theme(
                    "AMOLED",
                    true,
                    mapOf(
                        "fondo" to 0xFF000000,
                        "superficie" to 0xFF000000,
                        "superficie2" to 0xFF121214,
                        "bordo" to 0xFF1F2024,
                        "bordoForte" to 0xFF3A3C44,
                        "foglioGrigio" to 0xFF000000,
                        "foglio" to 0xFF121214,
                        "vetro" to 0xFF121214,
                    ),
                ),
            "gray" to
                Theme(
                    "Grigio scuro",
                    true,
                    mapOf(
                        "fondo" to 0xFF1B1B1F,
                        "superficie" to 0xFF1B1B1F,
                        "superficie2" to 0xFF26262B,
                        "bordo" to 0xFF303036,
                        "bordoForte" to 0xFF494951,
                        "testo" to 0xFFE4E2E6,
                        "testo2" to 0xFFC7C6CA,
                        "tenue" to 0xFF929096,
                        "accento" to 0xFFA8C7FA,
                        "pieno" to 0xFF0B4A9E,
                        "foglioGrigio" to 0xFF1B1B1F,
                        "foglio" to 0xFF26262B,
                        "vetro" to 0xFF26262B,
                    ),
                ),
            "darcula" to
                Theme(
                    "Darcula",
                    true,
                    mapOf(
                        "fondo" to 0xFF2B2B2B,
                        "superficie" to 0xFF313335,
                        "superficie2" to 0xFF3C3F41,
                        "bordo" to 0xFF434648,
                        "bordoForte" to 0xFF5E6163,
                        "testo" to 0xFFD6DADE,
                        "testo2" to 0xFFBBC0C5,
                        "tenue" to 0xFF9A9FA4,
                        "accento" to 0xFF6EA6DD,
                        "pieno" to 0xFF365880,
                        "persona" to 0xFF6EA6DD,
                        "notifica" to 0xFFD78B4A,
                        "giornale" to 0xFFB294BB,
                        "stella" to 0xFFFFC66D,
                        "pericolo" to 0xFFFF7B72,
                        "successo" to 0xFF7FAE68,
                        "foglioGrigio" to 0xFF2B2B2B,
                        "foglio" to 0xFF3C3F41,
                        "vetro" to 0xFF3C3F41,
                    ),
                ),
            "dracula" to
                Theme(
                    "Dracula",
                    true,
                    mapOf(
                        "fondo" to 0xFF21222C,
                        "superficie" to 0xFF282A36,
                        "superficie2" to 0xFF343746,
                        "bordo" to 0xFF3B3E50,
                        "bordoForte" to 0xFF565A75,
                        "testo" to 0xFFF8F8F2,
                        "testo2" to 0xFFD3D4DC,
                        "tenue" to 0xFF9EA4C4,
                        "accento" to 0xFFBD93F9,
                        "pieno" to 0xFF6B4BB5,
                        "persona" to 0xFFBD93F9,
                        "notifica" to 0xFFFFB86C,
                        "giornale" to 0xFFFF79C6,
                        "stella" to 0xFFF1FA8C,
                        "pericolo" to 0xFFFF7777,
                        "successo" to 0xFF50FA7B,
                        "foglioGrigio" to 0xFF21222C,
                        "foglio" to 0xFF343746,
                        "vetro" to 0xFF343746,
                    ),
                ),
            "nord" to
                Theme(
                    "Nord",
                    true,
                    mapOf(
                        "fondo" to 0xFF272C36,
                        "superficie" to 0xFF2E3440,
                        "superficie2" to 0xFF3B4252,
                        "bordo" to 0xFF414959,
                        "bordoForte" to 0xFF5C667B,
                        "testo" to 0xFFECEFF4,
                        "testo2" to 0xFFD8DEE9,
                        "tenue" to 0xFFA3ADC0,
                        "accento" to 0xFF88C0D0,
                        "pieno" to 0xFF476A94,
                        "persona" to 0xFF88C0D0,
                        "notifica" to 0xFFDD9A80,
                        "giornale" to 0xFFC5A0BE,
                        "stella" to 0xFFEBCB8B,
                        "pericolo" to 0xFFE88A93,
                        "successo" to 0xFFA3BE8C,
                        "foglioGrigio" to 0xFF272C36,
                        "foglio" to 0xFF3B4252,
                        "vetro" to 0xFF3B4252,
                    ),
                ),
        )

    /** Dark or light; null if the phone decides. */
    fun night(theme: String?) = ALL[theme]?.night
}
