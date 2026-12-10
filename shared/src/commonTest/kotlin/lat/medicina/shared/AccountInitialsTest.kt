package lat.medicina.shared

import lat.medicina.shared.presentation.ui.accountInitials
import kotlin.test.Test
import kotlin.test.assertEquals

class AccountInitialsTest {

    @Test
    fun derivesInitialsFromDotSeparatedName() {
        assertEquals("JP", accountInitials("juan.perez@gmail.com"))
    }

    @Test
    fun derivesInitialsFromSeparatorVariants() {
        assertEquals("MS", accountInitials("maria_sanchez@outlook.com"))
        assertEquals("AC", accountInitials("ana-cora+test@proton.me"))
    }

    @Test
    fun takesFirstTwoLettersWhenLocalPartHasOneSegment() {
        assertEquals("KE", accountInitials("kevin@medicina.lat"))
    }

    @Test
    fun uppercasesAndFallsBackForEmptyInput() {
        assertEquals("AB", accountInitials("a.b@x.io"))
        assertEquals("?", accountInitials(""))
        assertEquals("?", accountInitials("@medicina.lat"))
    }
}
