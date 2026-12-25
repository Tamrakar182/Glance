package com.manjul.glance.feature.settings

/** Something Glance ships or shows that others made. Without [file], the licence covers data and is only linked. */
class Credit(
    val name: String,
    val notice: String,
    val licence: String,
    val licenceUrl: String,
    val url: String,
    val file: String? = null,
)

/** Who made what, shown under Settings, Licences. `THIRD_PARTY_NOTICES.md` says the same; change both. */
object Credits {
    const val SOURCE = "https://github.com/Tamrakar182/Glance"

    val all = listOf(
        Credit(
            "Glance", "Copyright (c) 2026 Manjul Tamrakar", "MIT License",
            "https://opensource.org/license/mit", SOURCE, "licences/MIT.txt",
        ),
        Credit(
            "Hanken Grotesk", "The typeface. Copyright 2021 The Hanken Grotesk Project Authors. Bundled unmodified.",
            "SIL Open Font License 1.1", "https://openfontlicense.org", "https://github.com/marcologous/hanken-grotesk",
            "fonts/OFL.txt",
        ),
        Credit(
            "Kotlin standard library",
            "Copyright 2010-2024 JetBrains s.r.o and respective authors and developers. " +
                "Its collections are derived in part from GWT, copyright 2007-08 Google Inc. Includes JetBrains annotations.",
            "Apache License 2.0", "https://www.apache.org/licenses/LICENSE-2.0", "https://kotlinlang.org",
            "licences/Apache-2.0.txt",
        ),
        Credit(
            "Open-Meteo", "Weather data by Open-Meteo.com, shown when the Weather section is on. Temperatures are rounded.",
            "CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/", "https://open-meteo.com/",
        ),
        Credit(
            "GeoNames", "City names and coordinates, received through Open-Meteo. Coordinates are rounded.",
            "CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/", "https://www.geonames.org",
        ),
    )

    /** Licence files are broken at 70-odd columns; joining each paragraph lets it wrap to the screen instead. */
    fun paragraphs(text: String): List<String> = text.split(Regex("""\r?\n[ \t]*\r?\n"""))
        .map { block -> block.lines().map(String::trim).filter { line -> line.isNotEmpty() && line.any { it != '-' } }.joinToString(" ") }
        .filter(String::isNotEmpty)
}
