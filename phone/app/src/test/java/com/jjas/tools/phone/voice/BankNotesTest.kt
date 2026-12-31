package com.jjas.tools.phone.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class BankNotesTest {
    private fun s(t: String, x: String) = BankNotes.spoken("Nu", t, x)

    @Test fun purchase() = assertEquals("Nu. Compra aprobada. Compraste 245 pesos con 50 en OXXO con tu tarjeta",
        s("Compra aprobada", "Compraste $245.50 en OXXO con tu tarjeta **1234"))

    @Test fun thousands() = assertEquals("Nu. Recibiste un depósito. Te depositaron 1250 pesos por SPEI",
        s("Recibiste un depósito", "Te depositaron $1,250.00 por SPEI"))

    @Test fun promoSkipped() = assertNull(s("¡Aprovecha!", "Compra con 3 meses sin intereses desde $500"))
    @Test fun cashbackSkipped() = assertNull(s("Ganaste", "Recibiste $20 de cashback"))
    @Test fun codeSkipped() = assertNull(s("Código de verificación", "Tu código para el pago de $300 es 123456"))
    @Test fun noAmountSkipped() = assertNull(s("Tu pago", "Recuerda tu fecha de pago"))
    @Test fun emojiAndCard() = assertEquals("Nu. Pago con tarjeta. Pagaste 89 pesos en Uber",
        s("💳 Pago con tarjeta", "Pagaste $89 en Uber terminación 4321"))

    @Test fun realMovementWithPromoWords() {
        assertNotNull(BankNotes.spoken("Nu", "Compra", "Compraste $3,600 a 6 meses sin intereses en LIVERPOOL"))
        assertNotNull(BankNotes.spoken("Nu", "Cashback", "Recibiste $12.50 de cashback"))
        assertNull(BankNotes.spoken("Nu", "Promo", "Aprovecha 6 meses sin intereses en tu compra de $3,000"))
        assertNull(BankNotes.spoken("Nu", "Compra", "Autoriza tu compra de $500 con tu CVV dinámico"))
    }

    @Test fun webPagesRefused() {
        val s = com.jjas.tools.phone.metro.BalanceServer
        assertTrue(s.fromWebPage(listOf("Host: 127.0.0.1:4790", "Origin: https://example.com")))
        assertTrue(s.fromWebPage(listOf("Sec-Fetch-Dest: image", "Sec-Fetch-Mode: no-cors")))
        assertFalse(s.fromWebPage(listOf("Host: 127.0.0.1:4790", "User-Agent: okhttp/4")))
        assertFalse(s.fromWebPage(listOf("Origin: null", "Sec-Fetch-Mode: cors", "Sec-Fetch-Dest: empty")))
    }
}
