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

    @Test
    fun `redacts lowercase and mixed-case PAN numbers`() {
        val raw = "Member PAN abcde1234f and secondary AbCdE9876z on file."
        val res = PersonalInfoRedactor.redact(raw)

        assertFalse(res.clean.contains("abcde1234f"))
        assertFalse(res.clean.contains("AbCdE9876z"))
        assertTrue(res.removed.size == 2)
    }

    @Test
    fun `redacts uppercase and compound-labeled names from PDF or OCR text`() {
        val raw = "MEMBER: PRIYA SHARMA and Member Name: Alice Smith agree to ₹999/month."
        val res = PersonalInfoRedactor.redact(raw)

        assertFalse(res.clean.contains("PRIYA SHARMA"))
        assertFalse(res.clean.contains("Alice Smith"))
        assertTrue(res.clean.contains("₹999/month"))
    }
}
