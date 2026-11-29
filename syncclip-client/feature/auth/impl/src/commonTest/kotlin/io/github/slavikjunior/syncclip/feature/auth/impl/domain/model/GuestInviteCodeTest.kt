package io.github.slavikjunior.syncclip.feature.auth.impl.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** US-025: гость может вставить ссылку из QR или сам токен. */
internal class GuestInviteCodeTest {

    @Test
    fun `share uri is parsed into the invite token`() {
        assertEquals(
            "abc.def.ghi",
            GuestInviteCode.parse("syncclip://guest?token=abc.def.ghi"),
        )
    }

    @Test
    fun `raw token is accepted as is`() {
        assertEquals("raw-token", GuestInviteCode.parse("  raw-token \n"))
    }

    @Test
    fun `empty or malformed codes are rejected`() {
        assertNull(GuestInviteCode.parse(""))
        assertNull(GuestInviteCode.parse("   "))
        assertNull(GuestInviteCode.parse("syncclip://guest"))
        assertNull(GuestInviteCode.parse("syncclip://guest?other=1"))
    }

    @Test
    fun `extra query parameters do not hide the token`() {
        assertEquals(
            "abc",
            GuestInviteCode.parse("syncclip://guest?expires=1&token=abc&x=2"),
        )
    }
}
