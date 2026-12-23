package com.example.voice

import com.example.ui.AppDestination
import java.util.Locale

/**
 * Pure-JVM deterministic fast-path parser for instant Hindi, Hinglish, and English
 * confirmations, cancellations, hands-free control, disambiguation numbers,
 * navigation commands, and quick read-only queries.
 */
object LocalVoiceParser {

    private val PUNCT_REGEX = Regex("[^\\p{L}\\p{M}\\p{N}\\s]")
    private val SPACE_REGEX = Regex("\\s+")

    private val CONFIRM_EXACT = setOf(
        "yes", "yeah", "yep", "yup", "ok", "okay", "sure", "confirm", "confirmed",
        "save", "save it", "do it", "proceed", "yes save", "yes confirm", "go ahead",
        "haan", "ha", "han", "hanji", "haan ji", "ha ji", "ji haan", "ji", "bilkul",
        "theek hai", "thik hai", "sahi hai", "kar do", "kardo", "save kar do",
        "save kardo", "confirm kar do", "haan save karo", "haan save kar do",
        "haan kar do", "haan kardo", "haan bhej do", "haan print karo",
        "haan delete karo", "haan delete kar do", "haan theek hai",
        "हाँ", "हां", "हा", "जी", "जी हाँ", "ठीक है", "सही है", "कर दो",
        "सेव", "सेव करो", "सेव कर दो", "कन्फर्म", "कन्फर्म करो", "हाँ सेव करो",
        "हाँ कर दो", "बिल्कुल", "ओके", "भेज दो", "प्रिंट करो"
    )

    private val CANCEL_EXACT = setOf(
        "no", "nope", "cancel", "stop", "abort", "never mind", "nevermind", "skip",
        "dont save", "don t save", "no cancel", "cancel it", "nah",
        "nahi", "nahin", "na", "nhi", "mat karo", "mat kar", "mat", "rehne do",
        "rehnedo", "chod do", "chhod do", "hatao", "nahi cancel", "nahi cancel karo",
        "cancel karo", "cancel kar do", "nahi rehne do", "ruko", "galat hai",
        "नहीं", "नही", "ना", "मत करो", "कैंसल", "कैंसल करो", "रद्द", "रद्द करो",
        "रहने दो", "छोड़ दो", "रुको", "गलत है"
    )

    private val STOP_HANDS_FREE_PHRASES = listOf(
        "stop listening", "turn off hands free", "hands free off", "disable hands free",
        "mic band", "voice band", "sunna band", "hands free band", "voice off",
        "band karo", "band kar do", "chup ho jao", "close voice", "exit voice",
        "माइक बंद", "आवाज बंद", "वॉइस बंद", "बंद करो", "सुनना बंद"
    )

    private val NAV_RULES: List<Pair<List<String>, VoiceAction>> = listOf(
        listOf("held bill", "parked bill", "hold bill", "hold list", "ruka hua bill", "ruke hue bill", "होल्ड बिल", "रुका हुआ बिल") to VoiceAction.OpenHeldBillsTab,
        listOf("item demand", "demand list", "demand tab", "waiting customer", "waiting customers", "customer request", "customer demand", "demand", "डिमांड", "ग्राहक मांग", "मांग") to VoiceAction.OpenItemDemand,
        listOf("auto po", "purchase order generator", "draft po", "po banao", "पीओ बनाओ") to VoiceAction.OpenAutoPoGenerator,
        listOf("debit note", "purchase return", "supplier return", "return note", "maal wapsi", "डेबिट नोट", "रिटर्न नोट", "खरीद वापसी") to VoiceAction.OpenPurchaseReturnsTab,
        listOf("purchase order", "open po", "po list", "po dikhao", "order list", "परचेस ऑर्डर") to VoiceAction.OpenPurchaseOrdersTab,
        listOf("purchase", "purchases", "kharid", "khareed", "supplier bill", "खरीद", "परचेस") to VoiceAction.OpenPurchasesTab,
        listOf("khata", "udhaar", "udhar", "credit book", "baki", "baaki", "customer ledger", "खाता", "उधार", "बकाया") to VoiceAction.OpenKhataTab,
        listOf("day book", "daybook", "cash flow", "cashflow", "roznamcha", "roz namcha", "galla", "aaj ka hisab", "aaj ka cash", "डे बुक", "कैश फ्लो", "रोजनामचा", "गल्ला") to VoiceAction.OpenDayBook,
        listOf("printer setup", "thermal printer", "printer setting", "printer settings", "bluetooth printer", "printer", "प्रिंटर", "प्रिंटर सेटअप") to VoiceAction.OpenPrinterSetup,
        listOf("setting", "settings", "business setting", "settings kholo", "सेटिंग", "सेटिंग्स") to VoiceAction.OpenSettings,
        listOf("calculator", "calc", "hisab machine", "hisaab", "कैलकुलेटर", "हिसाब") to VoiceAction.NavigateTo(AppDestination.CALCULATOR),
        listOf("inventory", "stock", "saman", "items", "maal", "godam", "इन्वेंटरी", "स्टॉक", "सामान", "माल") to VoiceAction.NavigateTo(AppDestination.INVENTORY),
        listOf("billing", "invoice", "invoices", "bills", "bill list", "बिलिंग", "इनवॉइस", "बिल") to VoiceAction.NavigateTo(AppDestination.BILLING),
        listOf("overview", "home", "dashboard", "main screen", "shuru", "होम", "डैशबोर्ड", "ओवरव्यू") to VoiceAction.NavigateTo(AppDestination.OVERVIEW)
    )

    private val NAV_VERB_HINTS = listOf(
        "open", "go to", "goto", "show", "switch to", "navigate", "take me to",
        "kholo", "khol do", "dikhao", "dikha do", "jao", "chalo", "le chalo",
        "खोलो", "खोल दो", "दिखाओ", "दिखा दो", "जाओ", "चलो"
    )

    private val LOW_STOCK_PHRASES = listOf(
        "low stock", "out of stock", "khatam hone wala", "kam stock", "konsa saman kam",
        "kaun sa saman kam", "shortage", "restock list", "लो स्टॉक", "कम स्टॉक", "खत्म सामान"
    )

    private val BACK_EXACT = setOf(
        "back", "go back", "close", "piche", "peeche", "wapas", "wapasi", "band",
        "पीछे", "वापस", "बंद"
    )

    fun normalize(raw: String): String {
        return raw.lowercase(Locale.ROOT)
            .replace(PUNCT_REGEX, " ")
            .replace(SPACE_REGEX, " ")
            .trim()
    }

    fun isConfirmPhrase(raw: String): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty()) return false
        if (norm in CONFIRM_EXACT) return true
        // Handle short prefix like "haan bilkul save" or "yes please"
        val words = norm.split(' ')
        if (words.size <= 3 && words.first() in setOf("yes", "haan", "han", "ha", "confirm", "हाँ", "हां", "ok", "okay")) {
            return words.none { it in setOf("no", "nahi", "nahin", "cancel", "not", "mat", "नहीं", "कैंसल") }
        }
        return false
    }

    fun isCancelPhrase(raw: String): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty()) return false
        if (norm in CANCEL_EXACT) return true
        val words = norm.split(' ')
        if (words.size <= 3 && words.first() in setOf("no", "nahi", "nahin", "nhi", "cancel", "mat", "नहीं", "कैंसल")) {
            return true
        }
        return false
    }

    fun isStopHandsFreePhrase(raw: String): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty()) return false
        return STOP_HANDS_FREE_PHRASES.any { norm == it || norm.contains(it) }
    }

    /**
     * Parses a 1-based disambiguation pick from speech such as "1", "pehla", "second", "do", etc.
     * Returns null if not a clear selection.
     */
    fun parseSelectionIndex(raw: String, maxOptions: Int): Int? {
        if (maxOptions <= 0) return null
        val norm = normalize(raw)
        if (norm.isEmpty()) return null
        val directNum = norm.toIntOrNull()
        if (directNum != null && directNum in 1..maxOptions) return directNum

        val tokens = norm.split(' ').toSet()
        val mapping = listOf(
            1 to setOf("1", "one", "first", "1st", "ek", "pehla", "pehli", "pahla", "पहला", "पहली", "एक"),
            2 to setOf("2", "two", "second", "2nd", "do", "dusra", "doosra", "dusri", "दूसरा", "दूसरी", "दो"),
            3 to setOf("3", "three", "third", "3rd", "teen", "teesra", "tisra", "teesri", "तीसरा", "तीसरी", "तीन"),
            4 to setOf("4", "four", "fourth", "4th", "char", "chaar", "chautha", "चौथा", "चार"),
            5 to setOf("5", "five", "fifth", "5th", "paanch", "panch", "panchwa", "पांचवा", "पाँचवा", "पांच")
        )
        for ((idx, aliases) in mapping) {
            if (idx <= maxOptions && tokens.any { it in aliases }) {
                if (tokens.size <= 3) return idx
            }
        }
        return null
    }

    /**
     * Attempts instant deterministic parsing when NO confirmation or disambiguation is active.
     * Returns null for free-form business orders/mutations that should go to Gemini structured NLU.
     */
    fun parseFastAction(raw: String): VoiceAction? {
        val norm = normalize(raw)
        if (norm.isEmpty()) return null

        if (isStopHandsFreePhrase(raw)) return VoiceAction.StopHandsFree

        if (norm in BACK_EXACT || norm == "go back please" || norm == "piche jao" || norm == "wapas jao") {
            return VoiceAction.GoBack
        }

        // Quick low-stock read-only query (only if no mutation verbs like add/delete/update/stock badhao)
        if (LOW_STOCK_PHRASES.any { norm.contains(it) } && !containsAny(norm, listOf("banao", "order", "po", "add", "delete", "बनाओ"))) {
            return VoiceAction.QueryLowStock
        }

        // Pure navigation commands must be short and must not carry item quantities/amounts/mutation verbs
        val wordCount = norm.split(' ').size
        val hasDigit = norm.any(Char::isDigit)
        if (!hasDigit && wordCount <= 5) {
            val isNavStyled = NAV_VERB_HINTS.any { norm.contains(it) } || wordCount <= 2
            val isExplicitOrderMutation = containsAny(
                norm,
                listOf(
                    "banao", "bana", "create", "add", "new", "delete", "remove", "hatao",
                    "badhao", "ghatao", "paid", "pay", "diya", "diye", "reminder", "whatsapp",
                    "bhejo", "send", "print", "hold", "park", "resume", "finalize", "settle",
                    "बनाओ", "डिलीट", "हटाओ", "प्रिंट", "भेजो", "दिए", "दिया", "लिखो"
                )
            )
            if (isNavStyled && !isExplicitOrderMutation) {
                for ((keywords, action) in NAV_RULES) {
                    if (keywords.any { norm.contains(it) }) {
                        return action
                    }
                }
            }
        }

        return null
    }

    /**
     * Fuzzy matches a spoken entity query against a live list of records.
     * Prefers exact normalized match -> prefix match -> substring/token overlap match.
     */
    fun <T> matchEntities(
        query: String,
        candidates: List<T>,
        nameSelector: (T) -> String,
        altKeySelector: (T) -> String = { "" }
    ): List<T> {
        val normQuery = normalize(query)
        if (normQuery.isEmpty() || candidates.isEmpty()) return emptyList()

        // 1. Exact match on name or alternate key (invoice number, holdTag, SKU)
        val exact = candidates.filter { item ->
            val n = normalize(nameSelector(item))
            val a = normalize(altKeySelector(item))
            n == normQuery || (a.isNotEmpty() && a == normQuery)
        }
        if (exact.isNotEmpty()) return exact

        // 2. Starts-with or contains full query
        val contains = candidates.filter { item ->
            val n = normalize(nameSelector(item))
            val a = normalize(altKeySelector(item))
            n.contains(normQuery) || (a.isNotEmpty() && a.contains(normQuery))
        }
        if (contains.isNotEmpty()) return contains

        // 3. Token overlap (ignoring common honorifics like ji/bhai/sir/traders)
        val stopWords = setOf("ji", "bhai", "sir", "madam", "ka", "ki", "ke", "wala", "wali", "the", "a", "bill", "item", "customer", "supplier")
        val qTokens = normQuery.split(' ').filter { it.length >= 2 && it !in stopWords }.toSet()
        if (qTokens.isEmpty()) return emptyList()

        val scored = candidates.mapNotNull { item ->
            val hay = (normalize(nameSelector(item)) + " " + normalize(altKeySelector(item))).trim()
            val hTokens = hay.split(' ').filter { it.length >= 2 }.toSet()
            val overlap = qTokens.count { qt -> hTokens.any { ht -> ht.contains(qt) || qt.contains(ht) } }
            if (overlap > 0) item to overlap else null
        }.sortedByDescending { it.second }

        if (scored.isEmpty()) return emptyList()
        val bestScore = scored.first().second
        return scored.filter { it.second == bestScore }.map { it.first }
    }

    private fun containsAny(text: String, keywords: List<String>): Boolean {
        val tokens = text.split(' ').toSet()
        return keywords.any { kw ->
            if (' ' in kw) text.contains(kw) else kw in tokens
        }
    }
}
