package com.fitme.app.domain.auth
import org.junit.Assert.*
import org.junit.Test
class AccountValidationTest {
    @Test fun emailIsTrimmedButMustBeWellFormed() {
        assertEquals("person@example.com", AccountValidation.email(" person@example.com "))
        listOf("", "fabricated", "x@", "person @example.com").forEach { assertThrows(IllegalArgumentException::class.java) { AccountValidation.email(it) } }
    }
    @Test fun passwordConfirmationAndLengthAreRequired() {
        AccountValidation.password("StrongSecret8", "StrongSecret8")
        assertThrows(IllegalArgumentException::class.java) { AccountValidation.password("short", "short") }
        assertThrows(IllegalArgumentException::class.java) { AccountValidation.password("StrongSecret8", "Mismatch") }
    }
    @Test fun profileNameMustBeRealInputNotBlankOrControlCharacters() {
        assertEquals("Lorraine", AccountValidation.name(" Lorraine "))
        listOf("   ", "a".repeat(81), "Name\u0000").forEach { assertThrows(IllegalArgumentException::class.java) { AccountValidation.name(it) } }
    }
}
