package com.meya.truecost.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalInfoRedactorTest {

    @Test
    fun `redacts member name phone email PAN and Aadhaar before cloud send`() {
        val raw = "Agreement for Member: Priya M. Phone: +91 98765 43210 Email: priya@example.com PAN ABCDE1234F Aadhaar 1234 5678 9012. Monthly fee ₹999."
        val res = PersonalInfoRedactor.redact(raw)

        assertFalse(res.clean.contains("Priya"))
        assertFalse(res.clean.contains("98765"))
        assertFalse(res.clean.contains("priya@example.com"))
        assertFalse(res.clean.contains("ABCDE1234F"))
        assertFalse(res.clean.contains("1234 5678 9012"))
        assertTrue(res.clean.contains("₹999"))
        assertTrue(res.removed.size >= 5)
    }
}
