package com.vibex.vibes.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatUtilsDetailsTest {

    @Test
    fun formatCountry_returnsExpectedRussianNames() {
        assertEquals("США", FormatUtils.formatCountry("US"))
        assertEquals("Великобритания", FormatUtils.formatCountry("gb"))
        assertEquals("Южная Корея", FormatUtils.formatCountry("KR"))
        assertEquals("Япония", FormatUtils.formatCountry("JP"))
        assertEquals("Customland", FormatUtils.formatCountry("", fallbackName = "Customland"))
    }

    @Test
    fun formatCountriesLine_deduplicatesAndLimitsToThree() {
        assertEquals(
            "Страна: США, Великобритания",
            FormatUtils.formatCountriesLine(listOf("США", "Великобритания", "США"))
        )
        assertEquals(
            "Страна: Франция, Германия, Италия",
            FormatUtils.formatCountriesLine(listOf("Франция", "Германия", "Италия", "Испания"))
        )
        assertEquals("", FormatUtils.formatCountriesLine(emptyList()))
    }

    @Test
    fun formatDirectorLine_formatsMovieAndSeriesCorrectly() {
        assertEquals(
            "Режиссёр: Кристофер Нолан",
            FormatUtils.formatDirectorLine(
                isTv = false,
                directors = listOf("Кристофер Нолан"),
                creators = emptyList()
            )
        )
        assertEquals(
            "Режиссёры: Джоэл Коэн, Итан Коэн",
            FormatUtils.formatDirectorLine(
                isTv = false,
                directors = listOf("Джоэл Коэн", "Итан Коэн", "Третий"),
                creators = emptyList()
            )
        )
        assertEquals(
            "Создатель: Винс Гиллиган",
            FormatUtils.formatDirectorLine(
                isTv = true,
                directors = listOf("Мишель Макларен"),
                creators = listOf("Винс Гиллиган")
            )
        )
        assertEquals(
            "Режиссёр: Стивен Моффат",
            FormatUtils.formatDirectorLine(
                isTv = true,
                directors = listOf("Стивен Моффат"),
                creators = emptyList()
            )
        )
        assertEquals(
            "",
            FormatUtils.formatDirectorLine(
                isTv = false,
                directors = emptyList(),
                creators = emptyList()
            )
        )
    }

    @Test
    fun episodeCode_formatsHumanReadableRussianLabel() {
        assertEquals("Сезон 1, Серия 1", FormatUtils.episodeCode(1, 1))
        assertEquals("Сезон 2, Серия 10", FormatUtils.episodeCode(2, 10))
        assertEquals("", FormatUtils.episodeCode(0, 1))
        assertEquals("", FormatUtils.episodeCode(1, 0))
    }
}
