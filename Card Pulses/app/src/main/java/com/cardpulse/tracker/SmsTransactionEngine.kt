package com.cardpulse.tracker

import java.text.NumberFormat
import java.util.Locale

data class ParsedTransaction(
    val amountPkr: Double,
    val merchant: String,
    val cardLast4: String?,
    val transactionDate: String?,
    val sender: String,
    val rawBody: String
)

data class ParseEvaluation(
    val senderMatched: Boolean,
    val matchedFilterToken: String?,
    val transaction: ParsedTransaction?,
    val rejectionReason: String?
)

object SmsTransactionEngine {

    const val DEFAULT_SENDER_FILTER = "14250, HBL"

    private val DECLINED_OR_REVERSAL_REGEX = Regex(
        """\b(declined|failed|unsuccessful|rejected|insufficient(?:\s+(?:funds|balance|limit))?|exceeded|blocked|not\s+authorized|invalid\s+card|reversed|reversal|refund(?:ed)?|credited\s+back|cancelled|canceled)\b""",
        RegexOption.IGNORE_CASE
    )

    private val OTP_REGEX = Regex(
        """\b(otp|one[\s-]time\s+password|verification\s+code|passcode|auth(?:entication)?\s+code|security\s+code|cvv|do\s+not\s+share)\b""",
        RegexOption.IGNORE_CASE
    )

    private val CHARGE_INDICATOR_REGEX = Regex(
        """\b(charged|debited|spent|purchased|purchase|used\s+at|pos\s+transaction)\b""",
        RegexOption.IGNORE_CASE
    )

    private val TRAILING_BALANCE_CLAUSE_REGEX = Regex(
        """(?:available|avl\.?|remaining)\s*(?:credit\s*)?(?:limit|balance|bal\.?)\s*(?:is|:)?\s*(?:PKR|RS\.?|Rs\.?)\s*[-]?\s*\d[\d,]*(?:\.\d{1,2})?""",
        RegexOption.IGNORE_CASE
    )

    private val CHARGE_AMOUNT_REGEX = Regex(
        """(?:for|of)\s+(?:PKR|RS\.?|Rs\.?)\s*[-]?\s*(\d[\d,]*(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val FALLBACK_AMOUNT_REGEX = Regex(
        """(?:PKR|RS\.?|Rs\.?)\s*[-]?\s*(\d[\d,]*(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val MERCHANT_PRIMARY_REGEX = Regex(
        """(?:charged|spent|debited|used)\s+at\s+(.+?)\s+(?:for|of)\s+(?:PKR|RS\.?|Rs\.?)""",
        RegexOption.IGNORE_CASE
    )

    private val MERCHANT_FALLBACK_REGEX = Regex(
        """\bat\s+(.+?)\s+(?:for|on|PKR|RS\.?|Rs\.?)""",
        RegexOption.IGNORE_CASE
    )

    private val CARD_LAST4_REGEX = Regex(
        """(?:ending\s+(?:with\s+|in\s+)?|[x*]{2,4})(\d{4})\b""",
        RegexOption.IGNORE_CASE
    )

    private val DATE_REGEX = Regex(
        """\bon\s+(\d{1,2}[/-][A-Za-z0-9]{2,9}[/-]\d{2,4})""",
        RegexOption.IGNORE_CASE
    )

    fun matchSenderToken(
        sender: String,
        configuredFilter: String = DEFAULT_SENDER_FILTER
    ): String? {
        val trimmedSender = sender.trim()
        if (trimmedSender.isEmpty()) return null

        val tokens = configuredFilter
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val senderDigits = trimmedSender.filter { it.isDigit() }
        val senderLower = trimmedSender.lowercase(Locale.ROOT)
        val senderSegments = senderLower
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.isNotEmpty() }

        for (token in tokens) {
            val isNumeric = token.all { it.isDigit() }
            if (isNumeric) {
                if (senderDigits.isEmpty()) continue
                val matched = senderDigits == token ||
                    (senderDigits.startsWith("0092") && senderDigits.drop(4) == token) ||
                    (senderDigits.startsWith("92") && senderDigits.drop(2) == token) ||
                    (senderDigits.startsWith("0") && senderDigits.drop(1) == token)
                if (matched) return token
            } else {
                val tokenLower = token.lowercase(Locale.ROOT)
                val matched = senderLower == tokenLower ||
                    senderSegments.contains(tokenLower) ||
                    (tokenLower.length >= 3 && senderLower.startsWith(tokenLower))
                if (matched) return token
            }
        }
        return null
    }

    fun matchesSenderFilter(
        sender: String,
        configuredFilter: String = DEFAULT_SENDER_FILTER
    ): Boolean = matchSenderToken(sender, configuredFilter) != null

    fun parseTransactionSms(
        body: String,
        sender: String = "14250",
        configuredFilter: String = DEFAULT_SENDER_FILTER
    ): ParsedTransaction? = evaluateTransactionSms(body, sender, configuredFilter).transaction

    fun evaluateTransactionSms(
        body: String,
        sender: String = "14250",
        configuredFilter: String = DEFAULT_SENDER_FILTER
    ): ParseEvaluation {
        val matchedToken = matchSenderToken(sender, configuredFilter)
        val senderMatched = matchedToken != null

        val trimmedBody = body.trim()
        if (trimmedBody.isEmpty()) {
            return ParseEvaluation(senderMatched, matchedToken, null, "SMS body is empty.")
        }

        if (OTP_REGEX.containsMatchIn(trimmedBody)) {
            return ParseEvaluation(senderMatched, matchedToken, null, "Ignored OTP / verification message.")
        }

        if (DECLINED_OR_REVERSAL_REGEX.containsMatchIn(trimmedBody)) {
            return ParseEvaluation(senderMatched, matchedToken, null, "Ignored declined, failed, or reversed transaction.")
        }

        if (!CHARGE_INDICATOR_REGEX.containsMatchIn(trimmedBody)) {
            return ParseEvaluation(senderMatched, matchedToken, null, "No valid card charge phrase detected.")
        }

        if (!senderMatched) {
            return ParseEvaluation(
                senderMatched = false,
                matchedFilterToken = null,
                transaction = null,
                rejectionReason = "Sender rejected by filter ($configuredFilter)."
            )
        }

        val sanitizedForAmount = TRAILING_BALANCE_CLAUSE_REGEX.replace(trimmedBody, " ")
        val amountMatch = CHARGE_AMOUNT_REGEX.find(sanitizedForAmount)
            ?: FALLBACK_AMOUNT_REGEX.find(sanitizedForAmount)
            ?: return ParseEvaluation(senderMatched, matchedToken, null, "Could not extract PKR amount.")

        val amountPkr = amountMatch.groupValues[1]
            .replace(",", "")
            .toDoubleOrNull()
            ?: return ParseEvaluation(senderMatched, matchedToken, null, "Extracted amount is invalid.")

        if (amountPkr <= 0.0) {
            return ParseEvaluation(senderMatched, matchedToken, null, "Extracted amount must be positive.")
        }

        val merchantMatch = MERCHANT_PRIMARY_REGEX.find(trimmedBody)
            ?: MERCHANT_FALLBACK_REGEX.find(trimmedBody)

        val merchant = merchantMatch?.groupValues?.getOrNull(1)
            ?.replace(Regex("""\s+"""), " ")
            ?.trimEnd('.', ',', ';', ':')
            ?.trim()
            ?.ifEmpty { "UNKNOWN MERCHANT" }
            ?: "UNKNOWN MERCHANT"

        val cardLast4 = CARD_LAST4_REGEX.find(trimmedBody)?.groupValues?.getOrNull(1)
        val transactionDate = DATE_REGEX.find(trimmedBody)?.groupValues?.getOrNull(1)

        return ParseEvaluation(
            senderMatched = true,
            matchedFilterToken = matchedToken,
            transaction = ParsedTransaction(
                amountPkr = amountPkr,
                merchant = merchant,
                cardLast4 = cardLast4,
                transactionDate = transactionDate,
                sender = sender.trim(),
                rawBody = trimmedBody
            ),
            rejectionReason = null
        )
    }

    fun formatRsAmount(amount: Double): String {
        val nf = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return "RS${nf.format(amount)}"
    }
}
