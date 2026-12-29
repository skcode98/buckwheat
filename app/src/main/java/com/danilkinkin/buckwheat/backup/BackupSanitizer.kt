package com.danilkinkin.buckwheat.backup

// Privacy transforms applied to the in-memory payload before serialization.
// They are best-effort redaction, not anonymization: MASKED keeps amounts and dates,
// ANONYMOUS additionally replaces identifying names with placeholders.
object BackupSanitizer {

    const val MASK = "•••"

    // String preferences that are functional settings rather than user content.
    // Everything else string-shaped is dropped in MASKED/ANONYMOUS (a profile name,
    // or a merchant list must never leak into a shared backup).
    private val FUNCTIONAL_STRING_PREFERENCE_KEYS = setOf(
        "currency",
        "budgetCurrency",
        "restedBudgetDistributionMethod",
        "spendDigestFrequency",
        "recurringAutoApplyMode",
        "voiceAiModel",
        "localAiModelId",
        "localAiBackend",
        // Appearance choices are functional settings, never user content.
        "theme",
        "appearance_accent",
        "appearance_font",
        "appearance_size",
        "appearance_spacing",
        "appearance_roundness",
        "appearance_density",
        "appearance_key_shape",
        "appearance_key_height",
        "appearance_icons",
        "appearance_buttons",
        "button_corners",
        // App language + widget design defaults: functional enum/locale choices.
        "locale",
        "voiceWidgetDesign",
        "categoryWidgetDesign",
        // Per-category color/icon overrides: functional display choices. The value is JSON
        // keyed by category name, so ANONYMOUS backups drop it (see maskPreferences).
        "categoryOverrides",
        // Money display format: functional display choices, not user content.
        "moneyFormatStyle",
        "moneyFormatDecimals",
        "moneyFormatGrouping",
        "moneyFormatSymbolPosition",
        // Home/Analytics card visibility + order: functional layout choices.
        "homeCards",
        "analyticsCards",
        // Default landing screen: a functional navigation choice, not user content.
        "landingScreen",
        // Home swipe destinations: functional navigation choices, not user content.
        "homeSwipeUp",
        "homeSwipeDown",
        "homeSwipeLeft",
        "homeSwipeRight",
        // Keypad start mode: a functional keyboard default, not user content.
        "keyboardStartMode",
        // Default privacy mode for exports: a functional enum name, never user content.
        "backupPrivacyMode",
    )

    fun sanitize(data: BackupData, mode: BackupMode): BackupData = when (mode) {
        BackupMode.FULL -> data
        BackupMode.MASKED -> mask(data, anonymous = false)
        BackupMode.ANONYMOUS -> mask(data, anonymous = true)
    }

    private fun mask(data: BackupData, anonymous: Boolean): BackupData {
        val accountNames = data.accounts.mapIndexed { index, account ->
            // Numbered placeholders: an identical mask for every account would make
            // distinct accounts indistinguishable when a masked backup is merged.
            account.id to if (anonymous) "Account ${index + 1}" else "$MASK ${index + 1}"
        }.toMap()

        val categoryNames = (
            data.savedCategories.map { it.name } +
                data.transactions.mapNotNull { it.category } +
                data.archivedTransactions.mapNotNull { it.category } +
                data.billItems.mapNotNull { it.category } +
                data.recurringTemplates.mapNotNull { it.category }
            ).distinct()
        val categoryPlaceholders = categoryNames.mapIndexed { index, name ->
            name to if (anonymous) "Category ${index + 1}" else name
        }.toMap()

        return data.copy(
            transactions = data.transactions.map { row ->
                row.copy(
                    comment = MASK,
                    note = null,
                    paymentMethod = null,
                    category = row.category?.let { categoryPlaceholders[it] },
                ).also { it.uid = row.uid }
            },
            archivedTransactions = data.archivedTransactions.map { row ->
                row.copy(
                    comment = MASK,
                    note = null,
                    paymentMethod = null,
                    category = row.category?.let { categoryPlaceholders[it] },
                ).also { it.uid = row.uid }
            },
            budgetPeriods = data.budgetPeriods.map { row ->
                row.copy().also { it.id = row.id }
            },
            accounts = data.accounts.map { account ->
                account.copy(
                    name = accountNames[account.id] ?: MASK,
                    bankGroup = "",
                    debitCards = "",
                    defaultMethod = "",
                    last4Digits = MASK,
                ).also { it.id = account.id }
            },
            savedTags = data.savedTags.mapIndexed { index, tag ->
                // Numbered masks (not a bare "•••") because saved_tags.name has a unique
                // index: two identical masked names would make the backup unrestorable.
                tag.copy(name = if (anonymous) "Tag ${index + 1}" else "$MASK ${index + 1}")
                    .also { it.id = tag.id }
            },
            savedCategories = data.savedCategories.mapIndexed { index, category ->
                category.copy(
                    name = if (anonymous) "Category ${index + 1}" else category.name,
                ).also { it.id = category.id }
            },
            recurringTemplates = data.recurringTemplates.map { row ->
                // The mandate key is a pseudonymous bank identity: keep it out of a
                // backup that is meant to be shareable.
                row.copy(
                    comment = MASK,
                    mandateKey = null,
                    category = row.category?.let { categoryPlaceholders[it] },
                )
            },
            savingsGoals = data.savingsGoals.mapIndexed { index, goal ->
                goal.copy(name = if (anonymous) "Goal ${index + 1}" else MASK)
            },
            billDetails = data.billDetails.map { row ->
                row.copy(merchantName = row.merchantName?.let { MASK }, receiptImagePath = null)
            },
            billItems = data.billItems.map { row ->
                row.copy(
                    itemName = MASK,
                    category = row.category?.let { categoryPlaceholders[it] },
                )
            },
            // Rule names and condition values are free user text (merchants, tags),
            // so a privacy-mode backup carries no rules at all.
            rules = emptyList(),
            // Merchant patterns and keyword rules are raw merchant/user text too.
            merchantRules = emptyList(),
            categoryKeywordRules = emptyList(),
            // Amounts/dates stay (same philosophy as transactions) but the free-text
            // note goes. AI chats are pure free text (questions, answers, tool
            // traces) and receipt bytes can carry merchant names, so privacy-mode
            // backups carry neither.
            balanceSnapshots = data.balanceSnapshots.map { row ->
                // id is a class-body property, so copy() drops it; without restoring
                // it every snapshot reads back as id 0 and the backup fails validation.
                row.copy(note = if (anonymous) "" else MASK).also { it.id = row.id }
            },
            agentConversations = emptyList(),
            agentMessages = emptyList(),
            agentArtifacts = emptyList(),
            ruleApplications = emptyList(),
            billImages = emptyMap(),
            // Tile layouts reference category names; only the masked mode keeps them.
            widgetLayouts = if (anonymous) emptyMap() else data.widgetLayouts,
            budgetPreferences = maskPreferences(data.budgetPreferences, anonymous),
            settingsPreferences = maskPreferences(data.settingsPreferences, anonymous),
        )
    }

    private fun maskPreferences(
        preferences: Map<String, BackupValue>,
        anonymous: Boolean,
    ): Map<String, BackupValue> = preferences.filter { (key, value) ->
        when (value) {
            is BackupValue.Str, is BackupValue.StrSet ->
                key in FUNCTIONAL_STRING_PREFERENCE_KEYS &&
                    // Override entries are keyed by category name: in an anonymized
                    // backup those names are replaced, so the raw JSON would leak them.
                    !(anonymous && key == "categoryOverrides")
            else -> true
        }
    }
}
