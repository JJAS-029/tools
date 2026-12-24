package com.jjas.tools.phone.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
