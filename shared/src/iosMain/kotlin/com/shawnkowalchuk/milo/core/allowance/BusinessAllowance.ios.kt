package com.shawnkowalchuk.milo.core.allowance

import com.shawnkowalchuk.milo.core.text.Locale
import platform.Foundation.currencyCode
import platform.Foundation.currencySymbol

// The iPhone's sign of the phone's money, as the Android one (BusinessAllowance.android.kt).

actual fun currencySymbolOf(locale: Locale): String {
    val ns = locale.nsLocale
    return ns.currencySymbol.takeIf { ns.currencyCode != null && it.isNotBlank() } ?: "$"
}
