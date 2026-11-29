package io.github.slavikjunior.syncclip.feature.history.impl.presentation.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** US-027: маска не раскрывает ни одного символа исходного текста. */
internal class PrivacyMaskTest {

    @Test
    fun `every visible symbol is replaced by a bullet`() {
        val masked = PrivacyMask.mask("secret-token")

        assertTrue(masked.isNotEmpty())
        assertTrue(masked.all { it == '•' })
        assertEquals("secret-token".length, masked.length)
    }

    @Test
    fun `spaces and line breaks keep the shape of the text`() {
        assertEquals("••••\n••••\n• •", PrivacyMask.mask("line\nnext\na b"))
    }

    @Test
    fun `long text is capped so the card height does not jump`() {
        val masked = PrivacyMask.mask("x".repeat(500))

        assertEquals(PrivacyMask.MAX_MARKS, masked.length)
    }

    @Test
    fun `empty text stays empty and whitespace-only text still shows a mark`() {
        assertEquals("", PrivacyMask.mask(""))
        assertEquals("•", PrivacyMask.mask("   ").trim())
    }
}
