package com.marvinjgarcia.bridge.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CodeFinderTest {
    @Test
    fun `finds the code in messages like the real ones`() = check(
        "Tu código de verificación es 482913. No lo compartas." to "482913",
        "Tu codigo de verificacion es: 7712" to "7712",
        "482913 es tu código de WhatsApp. No lo compartas con nadie." to "482913",
        "Tu código de WhatsApp: 482-913\n\nNo compartas este código con nadie\n4sgLq1p5sV6" to "482913",
        "G-482913 is your Google verification code." to "482913",
        "Your verification code is 482 913" to "482913",
        "<#> Your code is 90210345. FA+9qCX9VSu" to "90210345",
        "Use 048213 as your login code for Example. Don't share it." to "048213",
        "123456 is your one-time password. It expires in 10 minutes." to "123456",
        "@example.com #482913\nYour code is 482913" to "482913",
        "Your Steam Guard code is R7K2P" to "R7K2P",
        "Código de seguridad AB12CD34" to "AB12CD34",
        "Banco Ejemplo: clave dinamica 591204 para compra por Q1,250.00 en TIENDA el 30/12/2026 14:05" to "591204",
        "Compra de Q 1500 con tarjeta terminada en 4821. Tu clave es 730155" to "730155",
        "Su token es 8841 y vence en 5 minutos. Llame al 2234-5678 si no lo solicitó." to "8841",
        "Tu PIN para retirar USD 2000 es 662018" to "662018",
        "Hola Ana, usa la contraseña temporal 55120987 para entrar" to "55120987",
        "2FA: ingresa el código 2026 en la app. El código es 2026" to "2026",
        "Tu código es 482913" to "482913",
    )

    @Test
    fun `leaves alone what has no code`() = check(
        "Hola, nos vemos a las 1500 en la casa" to null,
        "Tu pedido 482913 va en camino" to null,
        "Consumo de Q1,250.00 con tu tarjeta terminada en 4821 el 30/12/2026" to null,
        "Tu código postal es 01010" to null,
        "Usa el código de descuento VERANO26 y ahorra" to null,
        "Your promo code SAVE2026 is waiting" to null,
        "No compartas tu clave ni tu PIN con nadie. Tarjeta terminada en 4821" to null,
        "Llámame al +502 5555 1234 para darte la clave" to null,
        "Llámame al 5555-1234 para darte la clave" to null,
        "Revisé el código, quedó listo desde 2024" to null,
        "¿Me pasas el código?" to null,
        "Actualiza tu contraseña antes del 31/12/2026" to null,
        "Compra por Q15000 pendiente de verificación" to null,
        "Sensitive notification content hidden" to null,
        "" to null,
    )

    @Test
    fun `a very long text does not take long`() {
        val text = "código " + "1234 5678-".repeat(20_000)
        val start = System.nanoTime()
        CodeFinder.find(text)
        assertEquals(true, System.nanoTime() - start < 2_000_000_000)
    }

    private fun check(vararg cases: Pair<String, String?>) =
        assertEquals(cases.toMap(), cases.associate { it.first to CodeFinder.find(it.first) })
}
