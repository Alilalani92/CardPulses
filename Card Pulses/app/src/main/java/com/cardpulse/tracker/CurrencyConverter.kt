package com.cardpulse.tracker

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

enum class SupportedCurrency(
    val code: String,
    val displayName: String,
    val symbol: String,
    val pkrPerUnit: Double
) {
    PKR("PKR", "Pakistani Rupee", "RS", 1.0),
    USD("USD", "US Dollar", "$", 278.50),
    AED("AED", "UAE Dirham", "AED ", 75.83),
    GBP("GBP", "British Pound", "£", 354.20),
    SAR("SAR", "Saudi Riyal", "SAR ", 74.26),
    EUR("EUR", "Euro", "€", 301.40)
}

object CurrencyConverter {

    fun convertFromPkr(
        amountPkr: Double,
        targetCurrency: SupportedCurrency
    ): Double {
        if (!amountPkr.isFinite() || amountPkr <= 0.0) return 0.0
        if (targetCurrency == SupportedCurrency.PKR) {
            return roundToTwoDecimals(amountPkr)
        }
        val rate = targetCurrency.pkrPerUnit
        if (rate <= 0.0) return 0.0
        return roundToTwoDecimals(amountPkr / rate)
    }

    fun formatCurrency(
        amountPkr: Double,
        targetCurrency: SupportedCurrency
    ): String {
        val converted = convertFromPkr(amountPkr, targetCurrency)
        val nf = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return "${targetCurrency.symbol}${nf.format(converted)}"
    }

    private fun roundToTwoDecimals(value: Double): Double =
        (value * 100.0).roundToLong() / 100.0
}
