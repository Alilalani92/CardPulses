package com.cardpulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsTransactionEngineTest {

    @Test
    fun parses_hbl_sms_with_hyphen_and_comma_amount() {
        val sms = "Dear Customer, Your HBL CreditCard (ending with 1948) has been charged at BIN HASHIM PHARMACY for PKR-7,609.00 on 21/Nov/2026."
        val parsed = SmsTransactionEngine.parseTransactionSms(sms, sender = "14250")
        assertNotNull(parsed)
        assertEquals(7609.0, parsed!!.amountPkr, 0.001)
        assertEquals("BIN HASHIM PHARMACY", parsed.merchant)
        assertEquals("1948", parsed.cardLast4)
    }

    @Test
    fun parses_four_digit_with_comma() {
        val sms = "Your HBL CreditCard has been charged at DARAZ for PKR 1,400 on 26/Nov/2026."
        val parsed = SmsTransactionEngine.parseTransactionSms(sms, sender = "14250")
        assertNotNull(parsed)
        assertEquals(1400.0, parsed!!.amountPkr, 0.001)
    }

    @Test
    fun parses_four_digit_without_comma() {
        val sms = "Your HBL CreditCard has been charged at DARAZ for PKR 1400 on 26/Nov/2026."
        val parsed = SmsTransactionEngine.parseTransactionSms(sms, sender = "14250")
        assertNotNull(parsed)
        assertEquals(1400.0, parsed!!.amountPkr, 0.001)
    }

    @Test
    fun parses_lakh_comma_format() {
        val sms = "Your HBL CreditCard has been charged at CARREFOUR for PKR 1,25,000.00 on 26/Nov/2026."
        val parsed = SmsTransactionEngine.parseTransactionSms(sms, sender = "14250")
        assertNotNull(parsed)
        assertEquals(125000.0, parsed!!.amountPkr, 0.001)
        assertEquals("CARREFOUR", parsed.merchant)
    }

    @Test
    fun ignores_trailing_available_limit_amount() {
        val sms = "Your HBL CreditCard has been charged at PSO for PKR 2,500.00 on 26/Nov/2026. Available limit is PKR 27,500.00"
        val parsed = SmsTransactionEngine.parseTransactionSms(sms, sender = "14250")
        assertNotNull(parsed)
        assertEquals(2500.0, parsed!!.amountPkr, 0.001)
    }

    @Test
    fun matches_all_pakistani_sender_variants() {
        val filter = "14250, HBL"
        val validSenders = listOf(
            "14250",
            "+14250",
            "+9214250",
            "9214250",
            "009214250",
            "014250",
            "+92-14250",
            "HBL",
            "hbl",
            "HBL-Alerts"
        )
        for (sender in validSenders) {
            assertTrue("Expected sender '$sender' to match", SmsTransactionEngine.matchesSenderFilter(sender, filter))
        }

        assertFalse(SmsTransactionEngine.matchesSenderFilter("8558", filter))
        assertFalse(SmsTransactionEngine.matchesSenderFilter("JazzCash", filter))
    }

    @Test
    fun rejects_declined_and_otp_messages() {
        val declinedSms = "Your HBL CreditCard transaction at DARAZ for PKR 5,000.00 was declined due to insufficient limit."
        val reversalSms = "Transaction of PKR 3,200.00 at FOODPANDA on your HBL CreditCard has been reversed."
        val otpSms = "Your OTP for HBL CreditCard transaction of PKR 9,500.00 is 482910. Do not share with anyone."

        assertNull(SmsTransactionEngine.parseTransactionSms(declinedSms, sender = "14250"))
        assertNull(SmsTransactionEngine.parseTransactionSms(reversalSms, sender = "HBL"))
        assertNull(SmsTransactionEngine.parseTransactionSms(otpSms, sender = "14250"))
    }

    @Test
    fun ensures_currency_conversion_logic_remains_consistent_with_current_mid_market_rates() {
        assertEquals(7609.0, CurrencyConverter.convertFromPkr(7609.0, SupportedCurrency.PKR), 0.001)

        val usdConverted = CurrencyConverter.convertFromPkr(27850.0, SupportedCurrency.USD)
        assertEquals(100.0, usdConverted, 0.01)

        val aedConverted = CurrencyConverter.convertFromPkr(7583.0, SupportedCurrency.AED)
        assertEquals(100.0, aedConverted, 0.01)

        assertEquals(0.0, CurrencyConverter.convertFromPkr(0.0, SupportedCurrency.USD), 0.001)
    }
}
