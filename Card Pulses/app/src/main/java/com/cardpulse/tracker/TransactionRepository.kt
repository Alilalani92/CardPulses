package com.cardpulse.tracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TrackedPurchase(
    val id: String,
    val merchant: String,
    val amountPkr: Double,
    val cardLast4: String?,
    val dateLabel: String,
    val sender: String,
    val rawSms: String,
    val createdAt: Long
)

class TransactionRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getStartingLimitPkr(): Double =
        java.lang.Double.longBitsToDouble(
            prefs.getLong(KEY_STARTING_LIMIT, java.lang.Double.doubleToRawLongBits(150_000.0))
        )

    fun setStartingLimitPkr(limit: Double) {
        prefs.edit().putLong(KEY_STARTING_LIMIT, java.lang.Double.doubleToRawLongBits(limit)).apply()
    }

    fun getSenderFilter(): String =
        prefs.getString(KEY_SENDER_FILTER, SmsTransactionEngine.DEFAULT_SENDER_FILTER)
            ?: SmsTransactionEngine.DEFAULT_SENDER_FILTER

    fun setSenderFilter(filter: String) {
        prefs.edit().putString(KEY_SENDER_FILTER, filter).apply()
    }

    fun getSelectedCurrency(): SupportedCurrency {
        val code = prefs.getString(KEY_CURRENCY, SupportedCurrency.PKR.code)
        return SupportedCurrency.entries.firstOrNull { it.code == code } ?: SupportedCurrency.PKR
    }

    fun setSelectedCurrency(currency: SupportedCurrency) {
        prefs.edit().putString(KEY_CURRENCY, currency.code).apply()
    }

    fun getTransactions(): List<TrackedPurchase> {
        val raw = prefs.getString(KEY_TRANSACTIONS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val list = mutableListOf<TrackedPurchase>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(
                TrackedPurchase(
                    id = obj.getString("id"),
                    merchant = obj.getString("merchant"),
                    amountPkr = obj.getDouble("amountPkr"),
                    cardLast4 = obj.optString("cardLast4").takeIf { it.isNotEmpty() },
                    dateLabel = obj.getString("dateLabel"),
                    sender = obj.getString("sender"),
                    rawSms = obj.getString("rawSms"),
                    createdAt = obj.getLong("createdAt")
                )
            )
        }
        return list
    }

    fun addTransaction(parsed: ParsedTransaction): TrackedPurchase {
        val current = getTransactions().toMutableList()
        val entry = TrackedPurchase(
            id = UUID.randomUUID().toString(),
            merchant = parsed.merchant,
            amountPkr = parsed.amountPkr,
            cardLast4 = parsed.cardLast4,
            dateLabel = parsed.transactionDate ?: "Today",
            sender = parsed.sender,
            rawSms = parsed.rawBody,
            createdAt = System.currentTimeMillis()
        )
        current.add(0, entry)
        saveTransactions(current)
        return entry
    }

    fun deleteTransaction(id: String) {
        val updated = getTransactions().filterNot { it.id == id }
        saveTransactions(updated)
    }

    fun clearPurchaseHistory() {
        // Keeps starting limit unchanged for the new billing cycle
        saveTransactions(emptyList())
    }

    private fun saveTransactions(items: List<TrackedPurchase>) {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("merchant", item.merchant)
                put("amountPkr", item.amountPkr)
                put("cardLast4", item.cardLast4 ?: "")
                put("dateLabel", item.dateLabel)
                put("sender", item.sender)
                put("rawSms", item.rawSms)
                put("createdAt", item.createdAt)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_TRANSACTIONS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "cardpulse_store"
        private const val KEY_STARTING_LIMIT = "starting_limit_pkr"
        private const val KEY_SENDER_FILTER = "sender_filter"
        private const val KEY_CURRENCY = "selected_currency"
        private const val KEY_TRANSACTIONS = "transactions_json"
    }
}
