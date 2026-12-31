package com.danilkinkin.buckwheat.wealth

internal val Group.canLink get() = this == Group.INCOME || this == Group.TRANSFER ||
    (allocation && this != Group.SAVING)

internal fun Group.defaultAccount(household: List<Entry>): Long =
    if (canLink && this != Group.TRANSFER)
        household.singleOrNull { it.group == Group.ACCOUNT }?.series ?: 0L
    else 0L

internal fun Entry.references(key: Long) = key != 0L && (account == key || destination == key)

internal fun Entry.effect(key: Long): Long = when {
    key == 0L -> 0L
    destination == key -> actual
    account != key -> 0L
    group == Group.INCOME -> actual
    else -> -actual
}

internal fun Entry.validLinks(keys: Set<Long>): Boolean = when {
    account == 0L -> destination == 0L
    !group.canLink || account !in keys -> false
    group == Group.TRANSFER -> destination in keys && destination != account
    else -> destination == 0L
}

// Used both for the confirmation preview and inside the write transaction.
internal fun balanceChanges(accounts: List<Entry>, old: Entry?, new: Entry?): List<Entry> =
    accounts.mapNotNull { account ->
        val key = account.series
        val delta = (new?.effect(key) ?: 0L) - (old?.effect(key) ?: 0L)
        if (delta == 0L) null else account.copy(balance = Math.addExact(account.balance, delta))
    }

internal fun carryLinked(selected: List<Entry>, existing: List<Entry>): List<Entry> {
    val keys = (selected + existing).filter { it.group == Group.ACCOUNT }.map { it.series }.toSet()
    return selected.map {
        val next = it.next()
        if (next.validLinks(keys)) next else next.copy(account = 0, destination = 0)
    }
}
