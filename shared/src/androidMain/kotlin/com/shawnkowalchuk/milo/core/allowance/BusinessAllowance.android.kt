package com.shawnkowalchuk.milo.core.allowance

import java.util.Currency
import java.util.Locale

actual fun currencySymbolOf(locale: Locale): String {
    val currency =
        try {
            Currency.getInstance(locale)
        } catch (_: IllegalArgumentException) {
            null
        }
    // A country with no money of its own ("XXX") has a sign that is only its letters.
    return currency?.takeIf { it.currencyCode != "XXX" }?.getSymbol(locale) ?: "$"
}
