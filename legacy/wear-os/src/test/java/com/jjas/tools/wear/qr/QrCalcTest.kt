package com.jjas.tools.wear.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up numbers only: never real personal data in this public repo. */
class QrCalcTest {
    // A made-up CLABE with a correct check digit: 002 (bank) 180 (city) 00000000001 (account) + check.
    private fun withCheck(seventeen: String): String {
        val w = intArrayOf(3, 7, 1)
        val sum = (0 until 17).sumOf { (seventeen[it] - '0') * w[it % 3] % 10 }
        return seventeen + ((10 - sum % 10) % 10)
    }

    @Test
    fun clabeCheckDigit() {
        val ok = withCheck("00218000000000001")
        assertTrue(clabeValid(ok))
        assertTrue(clabeValid(ok.chunked(6).joinToString(" "))) // typed with spaces
        val bad = ok.dropLast(1) + ((ok.last() - '0' + 1) % 10)
        assertFalse(clabeValid(bad))
        assertFalse(clabeValid("12345"))
        assertFalse(clabeValid(ok.dropLast(1) + "x"))
    }

    @Test
    fun payloads() {
        assertEquals("https://wa.me/525512345678", qrPayload(QrItem("W", QrType.WHATSAPP, listOf("55 1234 5678"))).getOrThrow())
        assertEquals("https://wa.me/525512345678", qrPayload(QrItem("W", QrType.WHATSAPP, listOf("+52 1 55 1234 5678"))).getOrThrow())
        assertTrue(qrPayload(QrItem("W", QrType.WHATSAPP, listOf("123"))).isFailure)

        val clabe = withCheck("00218000000000001")
        assertEquals("CLABE: $clabe\nTitular: Ana\nBanco: Banco X",
            qrPayload(QrItem("C", QrType.CLABE, listOf(clabe, "Ana", "Banco X"))).getOrThrow())

        assertEquals("""WIFI:T:WPA;S:Casa\;2;P:a\:b\\c;;""",
            qrPayload(QrItem("F", QrType.WIFI, listOf("Casa;2", """a:b\c"""))).getOrThrow())
        assertEquals("WIFI:T:nopass;S:Libre;;", qrPayload(QrItem("F", QrType.WIFI, listOf("Libre", ""))).getOrThrow())

        assertEquals("MECARD:N:Ana;TEL:+525512345678;;",
            qrPayload(QrItem("K", QrType.CONTACT, listOf("Ana", "5512345678"))).getOrThrow())
        assertTrue(qrPayload(QrItem("T", QrType.TEXT, listOf(" "))).isFailure)
    }

    @Test
    fun eachFieldIsCheckedRightAway() {
        assertEquals("La CLABE no es válida: revisa los 18 dígitos", fieldError(QrType.CLABE, 0, "1234"))
        assertEquals(null, fieldError(QrType.CLABE, 0, withCheck("00218000000000001")))
        assertEquals(null, fieldError(QrType.CLABE, 1, "")) // holder: optional
        assertEquals(null, fieldError(QrType.WIFI, 1, "")) // open network
        assertEquals("Este dato no puede ir vacío", fieldError(QrType.WIFI, 0, " "))
        assertTrue(isOptional(QrType.CLABE, 2))
        assertFalse(isOptional(QrType.WHATSAPP, 0))
    }

    @Test
    fun captionSaysWhatItIs() {
        val clabe = withCheck("00218000000000001")
        assertEquals("Cuenta CLABE · Banco X\n$clabe",
            qrCaption(QrItem("C", QrType.CLABE, listOf(clabe, "", "Banco X"))))
        assertEquals("Enlace · ejemplo.org", qrCaption(QrItem("L", QrType.TEXT, listOf("https://www.ejemplo.org/a?b=1"))))
        assertEquals("Texto", qrCaption(QrItem("T", QrType.TEXT, listOf("hola"))))
    }

    @Test
    fun hintsHideTheSecretAndListSurvivesSaving() {
        assertEquals("CLABE · ···0011", qrHint(QrItem("C", QrType.CLABE, listOf("000000000000000011"))))
        val l = listOf(QrItem("Wi‑Fi casa", QrType.WIFI, listOf("Casa", "x")), QrItem("Cobrar", QrType.TEXT, listOf("hola")))
        assertEquals(l, qrListFromJson(qrListJson(l)))
        assertTrue(qrListFromJson("basura").isEmpty())
    }
}
