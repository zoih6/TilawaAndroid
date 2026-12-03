package com.tilawa.android

import com.tilawa.android.data.QuranRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class QuranWordAlignmentTest {
    @Test
    fun stripsBasmalaOnNonFatihaNonTawbahFirstAyah() {
        val text = "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ الٓمٓ"
        val words = QuranRepository.splitDisplayWords(text, surah = 2, ayah = 1)
        assertEquals(listOf("الٓمٓ"), words)
    }

    @Test
    fun keepsBasmalaOnFatihaFirstAyah() {
        val text = "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ"
        val words = QuranRepository.splitDisplayWords(text, surah = 1, ayah = 1)
        assertEquals(4, words.size)
    }

    @Test
    fun handlesMergedUthmaniWords() {
        // 2:181 merges reference words 3 and 4 into display index 2
        assertEquals(2, QuranRepository.displayIndex(2, 181, 3))
        assertEquals(2, QuranRepository.displayIndex(2, 181, 4))
        assertEquals(3, QuranRepository.displayIndex(2, 181, 5))
    }
}
