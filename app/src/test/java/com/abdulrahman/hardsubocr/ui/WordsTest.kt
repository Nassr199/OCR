package com.abdulrahman.hardsubocr.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The word beside a count is the one Arabic asks for with that count. */
class WordsTest {
    @Test fun a_count_and_its_word() {
        assertEquals(
            listOf("بلا صور", "صورة واحدة", "صورتان", "3 صور", "10 صور", "11 صورة", "99 صورة", "100 صورة", "101 صورة", "103 صور", "1,990 صورة"),
            listOf(0, 1, 2, 3, 10, 11, 99, 100, 101, 103, 1_990).map(Words::pictures)
        )
        // after «في» and the like, or as what is done
        assertEquals(listOf("0 صورة", "صورة واحدة", "صورتين", "5 صور", "612 صورة"), listOf(0, 1, 2, 5, 612).map(Words::ofPictures))
        assertEquals(listOf("سطر واحد", "سطرين", "10 أسطر", "23 سطرًا", "100 سطر"), listOf(1, 2, 10, 23, 100).map(Words::ofLines))
        assertEquals(listOf("نقطتين", "4 نقاط"), listOf(2, 4).map(Words::ofPoints))
    }
}
