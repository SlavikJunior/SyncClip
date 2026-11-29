package io.github.slavikjunior.syncclip.feature.settings.impl.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** US-023: имя категории — 1–30 символов, без переводов строк. */
internal class CategoryNameRulesTest {

    @Test
    fun `valid names are trimmed and accepted`() {
        assertTrue(CategoryNameRules.isValid(CategoryNameRules.normalize("  Work  ")))
        assertTrue(CategoryNameRules.isValid("a".repeat(30)))
    }

    @Test
    fun `empty and too long names are rejected`() {
        assertFalse(CategoryNameRules.isValid(CategoryNameRules.normalize("   ")))
        assertFalse(CategoryNameRules.isValid("a".repeat(31)))
        assertFalse(CategoryNameRules.isValid("line\nbreak"))
    }
}
