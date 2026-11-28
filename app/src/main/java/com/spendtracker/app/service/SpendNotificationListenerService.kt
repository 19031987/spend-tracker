package com.spendtracker.app.service

import android.app.Notification
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.spendtracker.app.data.AppDatabase
import com.spendtracker.app.data.DedupKey
import com.spendtracker.app.data.DedupKind
import com.spendtracker.app.data.DedupSurvivor
import com.spendtracker.app.data.SpendDatabase
import com.spendtracker.app.data.TransactionEntity
import com.spendtracker.app.data.TransactionType
import com.spendtracker.app.data.isUnknownOrGenericMerchant
import com.spendtracker.app.data.TransferLeg
import com.spendtracker.app.data.UserPreferences
import com.spendtracker.app.domain.AiAlertReader
import com.spendtracker.app.llm.OnDeviceModel
import com.spendtracker.app.data.transferMatchNote
import com.spendtracker.app.data.mergedDedupCategory
import com.spendtracker.app.data.mergedDedupMerchant
import com.spendtracker.app.data.normalizeBankName
import com.spendtracker.app.data.resolvePreferredBankSource
import com.spendtracker.app.data.toDedupKey
import com.spendtracker.app.domain.CategorizationEngine
import com.spendtracker.app.domain.Classification
import com.spendtracker.app.domain.MatchType
import com.spendtracker.app.domain.MerchantRule
import com.spendtracker.app.parser.SpendParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToLong

class SpendNotificationListenerService : NotificationListenerService() {

    companion object {
        const val ACTION_NEW_EXPENSE = "com.spendtracker.app.ACTION_NEW_EXPENSE"
        private const val TAG = "SpendListenerService"
        private val roomDedupMutex = Mutex()
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val packageName = sbn.packageName ?: ""
        val extras = sbn.notification?.extras ?: return

        val title = extras.getString(Notification.EXTRA_TITLE)
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val content = bigText ?: text

        Log.d(TAG, "Notification received from pkg: $packageName | Title: $title | Content: $content")

        val parsed = SpendParser.parse(packageName, title, content)
        if (parsed != null) {
            val eventTimestamp = if (sbn.postTime > 0) sbn.postTime else System.currentTimeMillis()

            // Dynamic Bank Discovery: extract app label & package name and auto-register active account source
            val appLabel = runCatching {
                val pm = applicationContext.packageManager
                val appInfo = pm.getApplicationInfo(packageName, 0)
                pm.getApplicationLabel(appInfo).toString()
            }.getOrNull()?.trim()

            val detectedBankName = normalizeBankName(resolveBankName(packageName, parsed.source, appLabel))
            val parsedWithBank = parsed.copy(source = detectedBankName)

            Log.i(TAG, "Detected [${parsedWithBank.type}] ${parsedWithBank.source}: ${parsedWithBank.currency}${parsedWithBank.amount} at ${parsedWithBank.merchant} (${parsedWithBank.category})")

            // 1. Save to legacy SQLite database with duplicate protection
            val db = SpendDatabase(applicationContext)
            val rowId = db.insertExpense(parsedWithBank, eventTimestamp)
            if (rowId > 0) {
                // Send local broadcast to notify any legacy listeners
                val intent = Intent(ACTION_NEW_EXPENSE).apply {
                    putExtra("type", parsedWithBank.type)
                    putExtra("amount", parsedWithBank.amount)
                    putExtra("merchant", parsedWithBank.merchant)
                    putExtra("category", parsedWithBank.category)
                    putExtra("source", parsedWithBank.source)
                    setPackage(applicationContext.packageName)
                }
                sendBroadcast(intent)
            } else {
                Log.d(TAG, "Skipped duplicate notification event in SQLite: ${parsedWithBank.merchant} ${parsedWithBank.currency}${parsedWithBank.amount}")
            }

            // 2. Save directly into Room AppDatabase so Compose UI & Analytics update in real time!
            serviceScope.launch {
                roomDedupMutex.withLock {
                    try {
                        val roomDb = AppDatabase.get(applicationContext)

                        val sourceAccount = roomDb.accountDao().getOrCreate(detectedBankName)
                        val minorAmount = (parsedWithBank.amount * 100.0).roundToLong().coerceAtLeast(1L)
                        val txType = if (parsedWithBank.type.equals("IN", ignoreCase = true)) TransactionType.INCOME else TransactionType.EXPENSE

                        // Auto-categorize using rules from Room database
                        val rules = roomDb.catalogDao().getRules().mapNotNull { r ->
                            runCatching {
                                MerchantRule(
                                    id = r.id,
                                    matchType = MatchType.valueOf(r.matchType),
                                    pattern = r.pattern,
                                    categoryKey = r.categoryKey
                                )
                            }.getOrNull()
                        }
                        val categories = roomDb.catalogDao().getCategories()
                        val validKeys = categories.filter { !it.isHidden && it.type == txType }.map { it.key }.toSet()

                        val classification = CategorizationEngine.classify(
                            merchant = parsedWithBank.merchant,
                            rules = rules,
                            history = emptyList(),
                            validKeys = validKeys
                        )

                        val resolvedCategoryKey = when (classification) {
                            is Classification.Matched -> classification.categoryKey
                            else -> mapParsedCategoryToCatalogKey(parsedWithBank.category, txType, validKeys)
                        }

                        val signedAmount = if (txType == TransactionType.EXPENSE) -minorAmount else minorAmount
                        val merchantName = if (parsedWithBank.merchantIsFallback || isUnknownOrGenericMerchant(parsedWithBank.merchant, sourceAccount.name)) null else parsedWithBank.merchant

                        // Duplicate detection (see dedupDecision): same type and amount, never transfers;
                        // same bank (HSBC == Premier) within DEDUP_WINDOW_MILLIS, or a wallet alert
                        // (PayPal / Google Pay) + the funding bank's alert within WALLET_DEDUP_WINDOW_MILLIS.
                        val incomingKey = DedupKey(
                            amountMinor = minorAmount,
                            type = txType,
                            source = sourceAccount.name,
                            accountId = sourceAccount.id,
                            merchant = merchantName,
                            timestamp = eventTimestamp
                        )
                        val rawAlert = parsedWithBank.rawText.ifBlank { content.orEmpty() }
                        val incomingLeg = TransferLeg(
                            amountMinor = minorAmount,
                            type = txType,
                            source = sourceAccount.name,
                            category = resolvedCategoryKey,
                            timestamp = eventTimestamp,
                            note = "Captured from ${sourceAccount.name} alert: $rawAlert"
                        )
                        val repeatOfMatchedLeg = roomDb.transactionDao().isRepeatOfMatchedTransferLeg(incomingLeg)
                        val dedupHit = roomDb.transactionDao().findDedupMatch(incomingKey)
                        // Money out of one bank + the same amount into another within minutes: a move
                        // between the user's own accounts. Both legs are excluded from totals.
                        val transferOther = if (dedupHit == null) roomDb.transactionDao().findTransferCounterpart(incomingLeg) else null

                        if (repeatOfMatchedLeg) {
                            Log.i(TAG, "Skipped repeat alert for an already matched internal transfer leg")
                        } else if (dedupHit != null) {
                            val (existingTx, decision) = dedupHit
                            val existingKey = existingTx.toDedupKey()
                            val survivorKey = if (decision.survivor == DedupSurvivor.EXISTING) existingKey else incomingKey
                            val otherKey = if (decision.survivor == DedupSurvivor.EXISTING) incomingKey else existingKey
                            val preferredSource = resolvePreferredBankSource(existingTx.source, sourceAccount.name)
                            val preferredAccount = if (preferredSource.equals(sourceAccount.name, ignoreCase = true)) {
                                sourceAccount
                            } else {
                                roomDb.accountDao().getOrCreate(preferredSource)
                            }

                            // Update the existing record (vendor enrichment, bank preference) rather than creating a
                            // duplicate row. Type and amount sign are never changed here.
                            val enrichedMerchant = mergedDedupMerchant(survivorKey, otherKey, decision.kind)
                            val rawAlertText = parsedWithBank.rawText.ifBlank { content.orEmpty() }
                            val enrichedNote = when {
                                decision.kind == DedupKind.WALLET_BANK -> when {
                                    existingTx.note.isNullOrBlank() && rawAlertText.isNotBlank() ->
                                        "Captured from ${preferredAccount.name} alert: $rawAlertText"
                                    // The bank alert replaces the wallet's as the row's evidence; keep both texts.
                                    decision.survivor == DedupSurvivor.INCOMING && rawAlertText.isNotBlank() ->
                                        "Captured from ${preferredAccount.name} alert: $rawAlertText" +
                                            (existingTx.note?.let { "\n$it" } ?: "")
                                    else -> existingTx.note
                                }
                                existingTx.note.isNullOrBlank() && rawAlertText.isNotBlank() ->
                                    "Captured from ${preferredAccount.name} alert: $rawAlertText"
                                existingTx.note != null && (!merchantName.isNullOrBlank() && isUnknownOrGenericMerchant(existingTx.merchant, existingTx.source)) && rawAlertText.isNotBlank() ->
                                    "Captured from ${preferredAccount.name} alert: $rawAlertText"
                                existingTx.note != null && existingTx.note.contains("Premier", ignoreCase = true) ->
                                    if (rawAlertText.isNotBlank() && !isUnknownOrGenericMerchant(merchantName, preferredAccount.name)) {
                                        "Captured from ${preferredAccount.name} alert: $rawAlertText"
                                    } else {
                                        existingTx.note.replace(
                                            Regex("(?i)^Captured from\\s+(?:HSBC\\s+)?Premier(?:\\s+Account|\\s+Bank)?"),
                                            "Captured from ${preferredAccount.name}"
                                        )
                                    }
                                else -> existingTx.note
                            }
                            val enrichedCategory = mergedDedupCategory(existingTx.category, resolvedCategoryKey)

                            val enriched = existingTx.copy(
                                accountId = preferredAccount.id,
                                source = preferredAccount.name,
                                merchant = enrichedMerchant,
                                note = enrichedNote,
                                category = enrichedCategory
                            )
                            roomDb.transactionDao().update(enriched)
                            Log.i(TAG, "Deduplication (${decision.kind}): enriched existing transaction id=${existingTx.id} (bank=${preferredAccount.name}) instead of creating duplicate row")
                        } else {
                            val rawAlertText = parsedWithBank.rawText.ifBlank { content.orEmpty() }
                            val baseNote = "Captured from ${sourceAccount.name} alert: $rawAlertText"
                            val transaction = TransactionEntity(
                                accountId = sourceAccount.id,
                                amount = signedAmount,
                                category = if (transferOther != null) "INTERNAL_TRANSFER" else resolvedCategoryKey,
                                note = if (transferOther != null) transferMatchNote(baseNote, transferOther.source, transferOther.type) else baseNote,
                                timestamp = eventTimestamp,
                                type = txType,
                                excludeFromSpending = transferOther != null,
                                merchant = merchantName,
                                source = sourceAccount.name,
                                needsReview = true
                            )
                            if (transferOther != null) {
                                roomDb.transactionDao().update(
                                    transferOther.copy(
                                        category = "INTERNAL_TRANSFER",
                                        excludeFromSpending = true,
                                        note = transferMatchNote(transferOther.note, sourceAccount.name, txType)
                                    )
                                )
                                Log.i(TAG, "Matched internal transfer with existing transaction id=${transferOther.id}")
                            }

                            val insertedId = roomDb.transactionDao().insert(transaction)
                            if (merchantName == null) readWithOnDeviceModel(insertedId, rawAlertText, sourceAccount.name)
                            Log.i(TAG, "Successfully inserted transaction into Room db (id=$insertedId, source=${sourceAccount.name}, merchant=${parsedWithBank.merchant}, cat=$resolvedCategoryKey)")
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to insert parsed notification into Room: ${e.message}", e)
                    }
                }
            }
        }
    }

    /**
     * The rules found no merchant: ask the on-device Gemma model (if the user switched it on and
     * chose a model file). The answer is checked by [AiAlertReader.validMerchant] before the row is
     * touched; the amount and direction stay as the rules read them. Runs after the row is saved,
     * so capture never waits for the model.
     */
    private fun readWithOnDeviceModel(txId: Long, alertText: String, bank: String) {
        val prefs = UserPreferences(applicationContext)
        if (!prefs.isAiReaderEnabled) return
        val modelPath = prefs.aiModelPath?.takeIf { java.io.File(it).canRead() }
        serviceScope.launch {
            try {
                val reply = modelPath?.let {
                    OnDeviceModel.generate(applicationContext, it, AiAlertReader.SYSTEM_PROMPT, AiAlertReader.prompt(alertText))
                }
                val reading = reply?.let { AiAlertReader.parseReply(it) }
                val merchant = AiAlertReader.validMerchant(alertText, reading?.merchant, bank)
                    ?.let { name -> SpendParser.cleanMerchantName(name, bank).ifBlank { name } }
                    ?.takeIf { !isUnknownOrGenericMerchant(it, bank) }
                val looksLikeTransfer = reading?.ownTransfer == true
                // Say in the note why nothing was filled in, so a failure is visible on the phone.
                val failure = when {
                    merchant != null || looksLikeTransfer -> null
                    modelPath == null -> "model file not found or not readable (Settings, Preferences)"
                    reply == null -> "the model did not load or did not answer"
                    else -> "Gemma found no merchant in this alert"
                }
                run {
                    roomDedupMutex.withLock {
                        val roomDb = AppDatabase.get(applicationContext)
                        val row = roomDb.transactionDao().getById(txId)
                        if (row != null && isUnknownOrGenericMerchant(row.merchant, row.source)) {
                            var category = row.category
                            if (merchant != null && (category == null || category == "OTHER_EXPENSE" || category == "OTHER_INCOME")) {
                                val rules = roomDb.catalogDao().getRules().mapNotNull { r ->
                                    runCatching {
                                        MerchantRule(
                                            id = r.id,
                                            matchType = MatchType.valueOf(r.matchType),
                                            pattern = r.pattern,
                                            categoryKey = r.categoryKey
                                        )
                                    }.getOrNull()
                                }
                                val validKeys = roomDb.catalogDao().getCategories()
                                    .filter { !it.isHidden && it.type == row.type }.map { it.key }.toSet()
                                val classification = CategorizationEngine.classify(merchant, rules, emptyList(), validKeys)
                                if (classification is Classification.Matched) category = classification.categoryKey
                            }
                            val lines = listOfNotNull(
                                failure?.let { "${AiAlertReader.NOTE_MARKER} $it" },
                                merchant?.let { "${AiAlertReader.NOTE_MARKER} merchant read on this phone by Gemma" },
                                if (looksLikeTransfer && row.category != "INTERNAL_TRANSFER") {
                                    "${AiAlertReader.NOTE_MARKER} looks like a move between your own accounts"
                                } else {
                                    null
                                }
                            )
                            if (lines.isNotEmpty()) {
                                roomDb.transactionDao().update(
                                    row.copy(
                                        merchant = merchant ?: row.merchant,
                                        category = category,
                                        note = (listOfNotNull(row.note?.trimEnd()) + lines).joinToString("\n")
                                    )
                                )
                                Log.i(TAG, "On-device model read transaction id=$txId (merchant set=${merchant != null})")
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "On-device model read failed: ${e.message}")
            }
        }
    }

    private fun mapParsedCategoryToCatalogKey(
        parsedCategory: String,
        txType: TransactionType,
        validKeys: Set<String>
    ): String {
        val normalized = parsedCategory.trim().uppercase(java.util.Locale.ROOT).replace(" ", "_")
        if (normalized in validKeys) return normalized

        val mapped = when (parsedCategory.trim().lowercase(java.util.Locale.ROOT)) {
            "groceries" -> "GROCERIES"
            "dining & drinks", "dining" -> "DINING"
            "transport & fuel", "transport" -> "TRANSPORT"
            "bills & subscriptions", "subscriptions" -> "SUBSCRIPTIONS"
            "utilities" -> "UTILITIES"
            "shopping" -> "SHOPPING"
            "entertainment" -> "ENTERTAINMENT"
            "income & salary", "salary" -> "SALARY"
            "freelance" -> "FREELANCE"
            "investment" -> "INVESTMENT"
            "gift" -> "GIFT"
            "refunds", "transfers in", "cashback & rewards", "top-ups & deposits", "money in", "other income" -> "OTHER_INCOME"
            else -> if (txType == TransactionType.INCOME) "OTHER_INCOME" else "OTHER_EXPENSE"
        }
        return if (mapped in validKeys) mapped else if (txType == TransactionType.INCOME) "OTHER_INCOME" else "OTHER_EXPENSE"
    }

    private fun resolveBankName(packageName: String, parsedSource: String, appLabel: String?): String {
        val normParsed = normalizeBankName(parsedSource)
        if (normParsed != "Others" && normParsed.isNotBlank()) {
            return normParsed
        }

        val pkgLower = packageName.lowercase(java.util.Locale.ROOT)
        val isSmsApp = pkgLower.contains("messaging") || pkgLower.contains("mms") ||
            packageName in listOf(
                "com.google.android.apps.messaging", "com.samsung.android.messaging",
                "com.android.mms", "com.android.messaging", "com.oneplus.mms"
            )

        if (!appLabel.isNullOrBlank() && !isSmsApp) {
            val labelLower = appLabel.lowercase(java.util.Locale.ROOT)
            when {
                labelLower.contains("chase") -> return "Chase"
                labelLower.contains("hsbc") || labelLower.contains("premier") -> return "HSBC"
                labelLower.contains("monzo") -> return "Monzo"
                labelLower.contains("starling") -> return "Starling"
                labelLower.contains("revolut") -> return "Revolut"
                labelLower.contains("barclay") -> return "Barclays"
                labelLower.contains("santander") -> return "Santander"
                labelLower.contains("natwest") || labelLower.contains("nat west") -> return "NatWest"
                labelLower.contains("lloyds") -> return "Lloyds"
                labelLower.contains("halifax") -> return "Halifax"
                labelLower.contains("nationwide") -> return "Nationwide"
                labelLower.contains("paypal") -> return "PayPal"
                labelLower.contains("google") || labelLower.contains("gpay") -> return "Google Pay"
                labelLower.contains("apple") -> return "Apple Pay"
                labelLower.contains("samsung") -> return "Samsung Pay"
                labelLower.contains("amex") || labelLower.contains("american express") -> return "Amex"
                labelLower.contains("tsb") -> return "TSB"
                labelLower.contains("rbs") || labelLower.contains("royal bank") -> return "RBS"
                labelLower.contains("first direct") || labelLower.contains("firstdirect") -> return "First Direct"
                labelLower.contains("virgin money") -> return "Virgin Money"
                labelLower.contains("metro") -> return "Metro Bank"
                labelLower.contains("kroo") -> return "Kroo"
                else -> {
                    val clean = appLabel
                        .replace(Regex("(?i)\\s*[:\\-•|].*"), "")
                        .replace(Regex("(?i)\\b(?:mobile banking|banking|mobile|uk|app|messages?|messaging|sms)\\b"), "")
                        .trim()
                    val cleanLower = clean.lowercase(java.util.Locale.ROOT)
                    if (clean.isNotBlank() && cleanLower !in listOf("bank", "banking", "messages", "messaging", "message", "sms", "mms")) {
                        val norm = normalizeBankName(clean)
                        if (norm != "Others" && norm.isNotBlank()) return norm
                    }
                }
            }
        }

        return when {
            pkgLower.contains("chase") || pkgLower.contains("jpmorgan") -> "Chase"
            pkgLower.contains("hsbc") || pkgLower.contains("premier") -> "HSBC"
            pkgLower.contains("monzo") || pkgLower.contains("getmondo") -> "Monzo"
            pkgLower.contains("starling") -> "Starling"
            pkgLower.contains("revolut") -> "Revolut"
            pkgLower.contains("barclay") -> "Barclays"
            pkgLower.contains("santander") -> "Santander"
            pkgLower.contains("natwest") -> "NatWest"
            pkgLower.contains("lloyds") -> "Lloyds"
            pkgLower.contains("halifax") -> "Halifax"
            pkgLower.contains("nationwide") -> "Nationwide"
            pkgLower.contains("paypal") -> "PayPal"
            pkgLower.contains("amex") || pkgLower.contains("americanexpress") -> "Amex"
            pkgLower.contains("tsb") -> "TSB"
            pkgLower.contains("rbs") -> "RBS"
            pkgLower.contains("firstdirect") -> "First Direct"
            pkgLower.contains("virginmoney") -> "Virgin Money"
            pkgLower.contains("metrobank") -> "Metro Bank"
            pkgLower.contains("kroo") -> "Kroo"
            pkgLower.contains("walletnfcrel") || pkgLower.contains("wallet") || pkgLower.contains("paisa") -> "Google Pay"
            pkgLower.contains("samsung") && pkgLower.contains("pay") -> "Samsung Pay"
            isSmsApp -> "Credit Card"
            else -> {
                val parts = packageName.split(".").filter {
                    it.length > 2 && it !in listOf("com", "org", "net", "android", "uk", "co", "app", "mobile", "banking", "messaging", "mms")
                }
                parts.lastOrNull()?.let {
                    val norm = normalizeBankName(it)
                    if (norm.equals("Bank", ignoreCase = true) || norm.equals("Banking", ignoreCase = true) || norm.equals("Others", ignoreCase = true)) "Others" else norm
                } ?: "Others"
            }
        }
    }
}
