package com.example.ui.screens

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max

internal data class ParsedKhataVoiceEntry(
    val amount: Double?,
    val suggestedMode: KhataTxMode,
    val detectedModeConflict: Boolean,
    val note: String,
    val paymentMethod: String?,
    val rawTranscript: String,
    val usedFullBalanceDefault: Boolean
)

internal fun computeProjectedKhataBalance(
    currentBalance: Double,
    amount: Double,
    mode: KhataTxMode
): Double {
    val cur = if (currentBalance.isFinite()) BigDecimal.valueOf(max(0.0, currentBalance)) else BigDecimal.ZERO
    val amt = if (amount.isFinite()) BigDecimal.valueOf(max(0.0, amount)) else BigDecimal.ZERO
    val next = when (mode) {
        KhataTxMode.CREDIT -> cur.add(amt)
        KhataTxMode.PAYMENT -> cur.subtract(amt).max(BigDecimal.ZERO)
        KhataTxMode.SETTLEMENT -> BigDecimal.ZERO
    }
    return next.setScale(2, RoundingMode.HALF_UP).toDouble()
}

private val wordUnits = mapOf(
    "zero" to 0.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0,
    "five" to 5.0, "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0,
    "ten" to 10.0, "eleven" to 11.0, "twelve" to 12.0, "thirteen" to 13.0,
    "fourteen" to 14.0, "fifteen" to 15.0, "sixteen" to 16.0, "seventeen" to 17.0,
    "eighteen" to 18.0, "nineteen" to 19.0,
    // Hindi / Hinglish units & teens
    "ek" to 1.0, "do" to 2.0, "teen" to 3.0, "char" to 4.0, "chaar" to 4.0,
    "paanch" to 5.0, "panch" to 5.0, "chhe" to 6.0, "che" to 6.0,
    "saat" to 7.0, "aath" to 8.0, "ath" to 8.0, "nau" to 9.0, "das" to 10.0,
    "gyarah" to 11.0, "barah" to 12.0, "terah" to 13.0, "chaudah" to 14.0,
    "pandrah" to 15.0, "solah" to 16.0, "satrah" to 17.0, "atharah" to 18.0,
    "unnees" to 19.0, "bees" to 20.0, "pachees" to 25.0, "pachchis" to 25.0
)

private val wordTens = mapOf(
    "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0, "fifty" to 50.0,
    "sixty" to 60.0, "seventy" to 70.0, "eighty" to 80.0, "ninety" to 90.0,
    // Hindi / Hinglish tens
    "tees" to 30.0, "chalis" to 40.0, "chaalis" to 40.0,
    "pachaas" to 50.0, "pachas" to 50.0, "saath" to 60.0, "sath" to 60.0,
    "sattar" to 70.0, "assi" to 80.0, "nabbe" to 90.0
)

private val wordMultipliers = mapOf(
    "hundred" to 100.0, "sau" to 100.0, "so" to 100.0,
    "thousand" to 1000.0, "hazaar" to 1000.0, "hazar" to 1000.0,
    "lakh" to 100000.0, "lac" to 100000.0
)

private val fractionalPrefixes = mapOf(
    "dedh" to 1.5,
    "derh" to 1.5,
    "dhai" to 2.5,
    "dhaai" to 2.5,
    "sava" to 1.25,
    "sawa" to 1.25,
    "aadha" to 0.5,
    "adha" to 0.5
)

private val numericAmountRegex = Regex(
    "(?:₹|rs\\.?|inr|\\$|€|£)?\\s*(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)(k)?\\b",
    RegexOption.IGNORE_CASE
)

private val settleKeywords = Regex(
    "\\b(settle|settled|settlement|poora|pura|full|clear|cleared|hisab|hisaab|baaki|baki\\s+clear)\\b",
    RegexOption.IGNORE_CASE
)

private val creditKeywords = Regex(
    "\\b(udhar|udhaar|credit|baki|baaki|lena|dukan\\s+khata|likh\\s+do|add\\s+credit|give\\s+credit)\\b",
    RegexOption.IGNORE_CASE
)

private val paymentKeywords = Regex(
    "\\b(paid|pay|payment|jama|mila|mile|received|receive|diya|diye|vasool|wapas|waapas|return)\\b",
    RegexOption.IGNORE_CASE
)

private val paymentMethods: List<Pair<Regex, String>> = listOf(
    Regex("\\b(gpay|google\\s*pay)\\b", RegexOption.IGNORE_CASE) to "GPay",
    Regex("\\b(phonepe|phone\\s*pay)\\b", RegexOption.IGNORE_CASE) to "PhonePe",
    Regex("\\b(paytm)\\b", RegexOption.IGNORE_CASE) to "Paytm",
    Regex("\\b(upi)\\b", RegexOption.IGNORE_CASE) to "UPI",
    Regex("\\b(cash|nagad|rokda)\\b", RegexOption.IGNORE_CASE) to "Cash",
    Regex("\\b(card|debit|credit\\s*card)\\b", RegexOption.IGNORE_CASE) to "Card",
    Regex("\\b(bank|transfer|neft|imps|online)\\b", RegexOption.IGNORE_CASE) to "Online"
)

private val noteNoiseWords = setOf(
    "rs", "rupee", "rupees", "rupaye", "rupaiye", "rp", "inr", "dollar", "dollars",
    "via", "by", "through", "from", "for", "of", "the", "a", "an", "and", "to", "in", "on",
    "ne", "ko", "se", "ka", "ki", "ke", "aur", "hai", "tha", "diya", "diye", "liya", "liye",
    "mila", "mile", "received", "paid", "payment", "pay", "jama", "settle", "settled",
    "settlement", "full", "poora", "pura", "clear", "cleared", "credit", "udhar", "udhaar",
    "give", "add", "record", "khata", "account", "balance", "hisab", "hisaab", "amount",
    "cash", "upi", "gpay", "phonepe", "paytm", "card", "online", "bank", "transfer", "nagad",
    "only", "please", "kar", "do", "karna", "kiya", "hua"
)

/**
 * Fast deterministic offline parser for spoken Khata entries in English, Hindi, or Hinglish.
 */
internal fun parseKhataVoiceTranscript(
    transcript: String,
    initialMode: KhataTxMode,
    currentBalance: Double
): ParsedKhataVoiceEntry {
    val cleanRaw = transcript.trim()
    if (cleanRaw.isEmpty()) {
        val defaultAmt = if (initialMode == KhataTxMode.SETTLEMENT && currentBalance > 0.005) {
            BigDecimal.valueOf(currentBalance).setScale(2, RoundingMode.HALF_UP).toDouble()
        } else null
        return ParsedKhataVoiceEntry(
            amount = defaultAmt,
            suggestedMode = initialMode,
            detectedModeConflict = false,
            note = "",
            paymentMethod = null,
            rawTranscript = "",
            usedFullBalanceDefault = defaultAmt != null
        )
    }

    // 1. Detect payment method
    val detectedMethod = paymentMethods.firstOrNull { (rx, _) -> rx.containsMatchIn(cleanRaw) }?.second

    // 2. Detect mode intent & conflict
    val hasSettle = settleKeywords.containsMatchIn(cleanRaw)
    val hasCredit = creditKeywords.containsMatchIn(cleanRaw)
    val hasPayment = paymentKeywords.containsMatchIn(cleanRaw) || detectedMethod != null

    val detectedMode: KhataTxMode? = when {
        hasSettle && currentBalance > 0.005 -> KhataTxMode.SETTLEMENT
        hasCredit && !hasPayment -> KhataTxMode.CREDIT
        hasPayment && !hasCredit -> KhataTxMode.PAYMENT
        else -> null
    }
    val hasConflict = detectedMode != null && detectedMode != initialMode
    val suggestedMode = detectedMode ?: initialMode

    // 3. Extract amount — digits first, then word-based Hindi/English parser
    val (digitAmount, afterDigitRemoval) = extractDigitAmount(cleanRaw)
    val (wordAmount, cleanedAfterWords) = if (digitAmount == null) {
        extractWordAmount(cleanRaw)
    } else {
        null to afterDigitRemoval
    }

    val rawParsedAmount = digitAmount ?: wordAmount
    val roundedParsed = rawParsedAmount
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?.let { BigDecimal.valueOf(it).setScale(2, RoundingMode.HALF_UP).toDouble() }

    val effectiveAmount: Double?
    val usedFullDefault: Boolean
    if (roundedParsed == null && (suggestedMode == KhataTxMode.SETTLEMENT || initialMode == KhataTxMode.SETTLEMENT) && currentBalance > 0.005) {
        effectiveAmount = BigDecimal.valueOf(currentBalance).setScale(2, RoundingMode.HALF_UP).toDouble()
        usedFullDefault = true
    } else {
        effectiveAmount = roundedParsed
        usedFullDefault = false
    }

    // 4. Build concise note from remaining meaningful tokens + payment method
    val note = buildConciseNote(
        textWithoutAmount = cleanedAfterWords,
        method = detectedMethod,
        mode = initialMode
    )

    return ParsedKhataVoiceEntry(
        amount = effectiveAmount,
        suggestedMode = suggestedMode,
        detectedModeConflict = hasConflict,
        note = note,
        paymentMethod = detectedMethod,
        rawTranscript = cleanRaw,
        usedFullBalanceDefault = usedFullDefault
    )
}

private fun extractDigitAmount(input: String): Pair<Double?, String> {
    val match = numericAmountRegex.find(input) ?: return null to input
    val numPart = match.groupValues[1].replace(",", "")
    val hasK = match.groupValues[2].isNotEmpty()
    val base = numPart.toDoubleOrNull() ?: return null to input
    val total = if (hasK) base * 1000.0 else base
    val remaining = input.removeRange(match.range)
    return total to remaining
}

private fun extractWordAmount(input: String): Pair<Double?, String> {
    val tokens = input.lowercase()
        .replace(Regex("[^a-z0-9\\s']"), " ")
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }

    var bestTotal: Double? = null
    var consumedStart = -1
    var consumedEnd = -1

    var i = 0
    while (i < tokens.size) {
        val tok = tokens[i]

        // Fractional Hindi prefixes: "dedh sau" = 150, "dhai hazaar" = 2500, "aadha hazaar" = 500
        val frac = fractionalPrefixes[tok]
        if (frac != null && i + 1 < tokens.size) {
            val mult = wordMultipliers[tokens[i + 1]]
            if (mult != null) {
                bestTotal = frac * mult
                consumedStart = i
                consumedEnd = i + 1
                break
            }
        }

        // Handle "saade <unit> <multiplier>" e.g., "saade teen sau" = 350
        if ((tok == "saade" || tok == "sade") && i + 2 < tokens.size) {
            val unit = wordUnits[tokens[i + 1]]
            val mult = wordMultipliers[tokens[i + 2]]
            if (unit != null && mult != null) {
                bestTotal = (unit + 0.5) * mult
                consumedStart = i
                consumedEnd = i + 2
                break
            }
        }

        val isStart = wordUnits.containsKey(tok) || wordTens.containsKey(tok) || wordMultipliers.containsKey(tok)
        if (isStart) {
            var total = 0.0
            var current = 0.0
            var j = i
            var matchedAny = false
            while (j < tokens.size) {
                val t = tokens[j]
                when {
                    t == "and" && j + 1 < tokens.size &&
                        (wordUnits.containsKey(tokens[j + 1]) || wordTens.containsKey(tokens[j + 1])) -> {
                        j++
                    }
                    wordUnits.containsKey(t) -> {
                        current += wordUnits.getValue(t)
                        matchedAny = true
                        j++
                    }
                    wordTens.containsKey(t) -> {
                        current += wordTens.getValue(t)
                        matchedAny = true
                        j++
                    }
                    wordMultipliers.containsKey(t) -> {
                        val mult = wordMultipliers.getValue(t)
                        if (mult == 100.0) {
                            current = (if (current == 0.0) 1.0 else current) * mult
                        } else {
                            total += (if (current == 0.0) 1.0 else current) * mult
                            current = 0.0
                        }
                        matchedAny = true
                        j++
                    }
                    else -> break
                }
            }
            if (matchedAny) {
                val candidate = total + current
                if (candidate > 0.0) {
                    bestTotal = candidate
                    consumedStart = i
                    consumedEnd = j - 1
                    break
                }
            }
        }
        i++
    }

    if (bestTotal == null) return null to input
    val kept = tokens.filterIndexed { idx, _ -> idx < consumedStart || idx > consumedEnd }.joinToString(" ")
    return bestTotal to kept
}

private fun buildConciseNote(
    textWithoutAmount: String,
    method: String?,
    mode: KhataTxMode
): String {
    val cleanedTokens = textWithoutAmount
        .replace(Regex("[₹$,]"), " ")
        .replace(Regex("[^A-Za-z0-9\\s\\-/]"), " ")
        .split(Regex("\\s+"))
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.lowercase() !in noteNoiseWords }

    val detail = cleanedTokens.joinToString(" ").trim()
    val raw = when {
        method != null && detail.isNotEmpty() -> "$method • $detail"
        method != null -> when (mode) {
            KhataTxMode.SETTLEMENT -> "Settled via $method"
            KhataTxMode.PAYMENT -> "$method payment"
            KhataTxMode.CREDIT -> "$method"
        }
        detail.isNotEmpty() -> detail.replaceFirstChar { it.uppercaseChar() }
        else -> ""
    }
    return raw.take(200)
}
