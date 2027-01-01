package com.danilkinkin.buckwheat.wealth

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.data.AppLockViewModel
import com.danilkinkin.buckwheat.ui.AppLockScreen
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.ui.syncTheme
import dagger.hilt.android.AndroidEntryPoint
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@AndroidEntryPoint
class WealthActivity : FragmentActivity() {
    private val lock: AppLockViewModel by viewModels()
    private val model: WealthModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
                if (it != null) model.pendingArchive.value = ArchiveDraft(ArchiveFile(it, false))
            }
            val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
                if (it != null) model.pendingArchive.value = ArchiveDraft(ArchiveFile(it, true))
            }
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                syncTheme(this@WealthActivity)
                lock.awaitInitialized()
                ready = true
            }
            if (ready && lock.isInitialized) BuckwheatTheme(dynamicColor = true) {
                if (lock.isLocked) AppLockScreen(lock)
                else {
                    val book by model.book.collectAsStateWithLifecycle()
                    WealthScreen(book, pickFile = { importing ->
                        if (importing) restore.launch(arrayOf("*/*"))
                        else export.launch("Wealth-${YearMonth.now()}.wealth")
                    }, change = model::applyChange)
                    var pending by model.pendingArchive
                    pending?.let { draft ->
                        ArchivePrompt(draft, { pending = null }) {
                            model.archive(draft.file, it)
                            pending = null
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lock.checkSmartTimeout()
    }

    override fun onStop() {
        if (!isChangingConfigurations) lock.armLock()
        super.onStop()
    }
}

internal fun money(value: Long): String =
    NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")).apply {
        minimumFractionDigits = if (value % 100 == 0L) 0 else 2
    }.format(BigDecimal.valueOf(value, 2))

internal enum class Page {
    MONTH, YEAR, CALENDAR, DETAILS, PICK, BUDGET, PORTFOLIO, DUES, TARGETS, TRENDS, SEARCH, TOOLS,
    REVIEW, CARRY, DEBT, HISTORY, PAYDAY, SETUP, STORY, HEALTH, XIRR
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WealthScreen(book: Book, pickFile: (Boolean) -> Unit = {}, change: (Change?) -> Unit) {
    var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
    var page by rememberSaveable { mutableStateOf(Page.MONTH) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    var owner by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf(Group.INCOME) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var eventId by rememberSaveable { mutableStateOf<Long?>(null) }
    var returnMonth by rememberSaveable { mutableStateOf<YearMonth?>(null) }
    var confirmation by remember { mutableStateOf<Change?>(null) }
    var payment by remember { mutableStateOf<Entry?>(null) }
    var writing by rememberSaveable { mutableStateOf<Int?>(null) }
    var undoMonth by remember { mutableStateOf<YearMonth?>(null) }
    var quick by rememberSaveable { mutableStateOf(false) }
    val groups = stringArrayResource(R.array.wealth_groups)
    val closed = month in book.closed
    val global = page == Page.SEARCH || page == Page.TOOLS
    val household = book.rows.filter { it.month == month }
    val filtered = book.rows.filter { owner.isEmpty() || it.owner == owner }
    val rows = filtered.filter { it.month == month }
    val options = if (closed) emptyList() else carryOptions(book.rows, month).filter { owner.isEmpty() || it.owner == owner }
    val draft = if (editing == 0L) Entry(month, group, owner = owner,
        account = group.defaultAccount(household))
        else household.find { it.id == editing }
    val monthLabel = month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
    fun finishEditing() {
        editing = null
        returnMonth?.let { month = it }
        returnMonth = null
    }
    fun back() {
        if (editing != null) {
            finishEditing()
            if (page == Page.PICK) page = Page.MONTH
        } else page = Page.MONTH
    }
    fun submit(action: Change) {
        if (book.busy) return
        writing = book.revision
        undoMonth = if (action is Change.Save || action is Change.Remove || action is Change.Carry) action.month else null
        change(action)
    }
    LaunchedEffect(book.revision, book.failed) {
        if (book.failed) {
            writing = null
            undoMonth = null
        }
        if (writing != null && writing != book.revision) {
            writing = null
            finishEditing()
            if (page == Page.PICK || page == Page.CARRY) page = Page.MONTH
            if (book.rows.none { it.owner == owner }) owner = ""
        }
    }
    BackHandler(enabled = editing != null || page != Page.MONTH) { if (!book.busy) back() }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding()) {
            if (book.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (book.failed) {
                Text(stringResource(R.string.wealth_error), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                if (book.revision == 0) TextButton(onClick = { change(null) }) { Text(stringResource(R.string.wealth_retry)) }
            }
            if (book.revision == 0) return@Column
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (page != Page.MONTH || draft != null) {
                    NavButton(R.drawable.ic_arrow_back, R.string.wealth_back) { if (!book.busy) back() }
                }
                val title = when {
                    draft != null -> stringResource(if (draft.id == 0L) R.string.wealth_add else R.string.wealth_edit)
                    page == Page.DETAILS -> groups[group.ordinal]
                    page == Page.YEAR -> stringResource(R.string.wealth_year)
                    page == Page.CALENDAR -> stringResource(R.string.wealth_calendar)
                    page == Page.PICK -> stringResource(R.string.wealth_add)
                    page != Page.MONTH -> stringResource(page.reportTitle())
                    else -> stringResource(R.string.wealth_heading)
                }
                Text(title, Modifier.weight(1f).padding(8.dp), style = MaterialTheme.typography.titleLarge)
                if (page == Page.MONTH && draft == null) {
                    NavButton(R.drawable.ic_search, R.string.wealth_search) { page = Page.SEARCH }
                    NavButton(R.drawable.ic_calendar, R.string.wealth_calendar) { page = Page.CALENDAR }
                }
            }
            // Editor is shown as a modal popup below (keeps record list visible context behind it).
            if (page != Page.PICK && page != Page.SETUP && !global) {
                Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                    NavButton(R.drawable.ic_arrow_back, if (page == Page.YEAR) R.string.wealth_prev_year else R.string.wealth_prev) {
                        month = if (page == Page.YEAR) month.minusYears(1) else month.minusMonths(1)
                    }
                    Text(if (page == Page.YEAR) month.year.toString() else monthLabel,
                        style = MaterialTheme.typography.titleMedium)
                    NavButton(R.drawable.ic_arrow_forward, if (page == Page.YEAR) R.string.wealth_next_year else R.string.wealth_next) {
                        month = if (page == Page.YEAR) month.plusYears(1) else month.plusMonths(1)
                    }
                }
                val members = book.rows.map { it.owner }.filter { it.isNotBlank() }.distinct()
                if (page != Page.HISTORY && members.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf("") + members).forEach { member ->
                        FilterChip(owner == member, { owner = member },
                            label = { Text(member.ifEmpty { stringResource(R.string.wealth_all) }) })
                    }
                }
            }
            if (page == Page.MONTH) {
                val sections = stringArrayResource(R.array.wealth_sections)
                val icons = listOf(R.drawable.ic_home, R.drawable.ic_payment_bank, R.drawable.ic_calendar, R.drawable.ic_analytics)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, windowInsets = WindowInsets(0)) {
                    sections.forEachIndexed { index, label ->
                        NavigationBarItem(selected = section == index, onClick = { section = index },
                            icon = { Icon(painterResource(icons[index]), null) }, label = { Text(label) })
                    }
                }
            }
            key(page, month, owner, section) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                    when (page) {
                        Page.MONTH -> {
                            when (section) {
                                0 -> {
                                    if (rows.isNotEmpty()) Summary(rows, MonthlyReview(filtered, month)) { page = Page.DUES }
                                    if (options.isNotEmpty()) {
                                        OutlinedButton({ page = Page.CARRY }, Modifier.fillMaxWidth()) {
                                            Text(stringResource(R.string.wealth_copy))
                                        }
                                    }
                                    Overview(rows, groups, closed, { page = it }, {
                                        group = it
                                        page = Page.DETAILS
                                        if (!closed && rows.none { row -> row.group == it }) editing = 0L
                                    }) {
                                        group = it.group
                                        page = Page.DETAILS
                                        if (!closed) editing = it.id
                                    }
                                }
                                1 -> {
                                    TextRow(Modifier.clickable { group = Group.ACCOUNT; page = Page.DETAILS },
                                        icon = painterResource(R.drawable.ic_payment_bank),
                                        text = groups[Group.ACCOUNT.ordinal],
                                        endCaption = money(rows.filter { it.group == Group.ACCOUNT }.sumOf { it.balance }))
                                    rows.filter { it.group == Group.ACCOUNT }.forEach { account ->
                                        EntryCard(account, closed, household) { editing = it.id }
                                    }
                                    Categories(groups, rows, skipAccounts = true) { group = it; page = Page.DETAILS }
                                    HelpNote(R.string.wealth_note)
                                }
                                2 -> PlanningMenu(false) { page = it }
                                else -> {
                                    PlanningMenu(true) { page = it }
                                    if (household.isNotEmpty() && !closed) TextButton({ owner = ""; page = Page.REVIEW }) {
                                        Text(stringResource(R.string.wealth_review_close))
                                    }
                                }
                            }
                        }
                        Page.PICK -> Panel(stringResource(R.string.wealth_add)) {
                            Categories(groups, null) { group = it; editing = 0L }
                        }
                        Page.SETUP -> GuidedSetup(rows, monthLabel, { group = it; editing = 0L }) {
                            page = Page.MONTH
                        }
                        Page.PAYDAY -> PaydayCards(rows, book.automatic, book.busy, {
                            submit(Change.Automation(month, it))
                        }) { page = it }
                        Page.DETAILS -> {
                            val items = rows.filter { it.group == group }
                            if (items.isEmpty()) {
                                Panel(groups[group.ordinal]) {
                                    EmptyState(modifier = Modifier.fillMaxWidth(),
                                        icon = painterResource(group.icon()), headline = groups[group.ordinal],
                                        description = stringResource(if (closed) R.string.wealth_closed else R.string.wealth_empty))
                                }
                            } else {
                                Panel(groups[group.ordinal]) {
                                    Text(items.size.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                items.forEach { item ->
                                    EntryCard(item, closed, household) { editing = it.id }
                                }
                            }
                        }
                        Page.YEAR -> {
                            val yearRows = filtered.filter { it.month.year == month.year }
                            Panel(stringResource(R.string.wealth_year)) {
                                Text(annual(Totals(yearRows)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                for (number in 1..12) {
                                    val target = month.withMonth(number)
                                    val items = yearRows.filter { it.month == target }
                                    TextRow(Modifier.clickable { month = target; page = Page.MONTH }, iconInset = false,
                                        text = target.format(DateTimeFormatter.ofPattern("MMMM")),
                                        description = if (items.isEmpty()) null else annual(Totals(items)))
                                }
                            }
                        }
                        Page.CALENDAR -> {
                            val dates = calendar(book.rows, month).filter { owner.isEmpty() || it.row.owner == owner }
                            Panel(stringResource(R.string.wealth_calendar)) {
                                if (dates.isEmpty()) Hint(R.string.wealth_empty_dates)
                                FinancialCalendar(month, dates, groups) { (date, row, maturity) ->
                                    TextRow(Modifier.clickable { eventId = row.id },
                                        iconInset = false, text = row.name, icon = painterResource(row.group.icon()),
                                        description = stringResource(if (maturity) R.string.wealth_end_label
                                            else R.string.wealth_due_label, date.toString()) + " · " + groups[row.group.ordinal],
                                        endCaption = row.owner)
                                }
                            }
                        }
                        Page.CARRY -> CarryForward(options, groups, book.busy) {
                            confirmation = Change.Carry(month, it)
                        }
                        Page.REVIEW -> {
                            if (rows.isEmpty()) Hint(R.string.wealth_empty)
                            else ReviewCards(MonthlyReview(filtered, month, household), groups, { page = it }) {
                                group = it
                                page = Page.DETAILS
                            }
                            Panel(stringResource(R.string.wealth_review)) {
                                when {
                                    closed -> Hint(R.string.wealth_closed)
                                    owner.isNotEmpty() -> OutlinedButton({ owner = "" }, Modifier.fillMaxWidth()) {
                                        Text(stringResource(R.string.wealth_review_household))
                                    }
                                    rows.isNotEmpty() -> Button({ confirmation = Change.Close(month) },
                                        Modifier.fillMaxWidth(), enabled = !book.busy) {
                                        Text(stringResource(R.string.wealth_close))
                                    }
                                    else -> Hint(R.string.wealth_no_data)
                                }
                            }
                        }
                        Page.DEBT -> DebtReview(MonthlyReview(filtered, month)) {
                            group = Group.LOAN
                            if (it == null || closed) page = Page.DETAILS else editing = it.id
                        }
                        Page.BUDGET -> Budget(rows, groups) { group = it; page = Page.DETAILS }
                        Page.PORTFOLIO -> Portfolio(rows, groups) { group = it; page = Page.DETAILS }
                        Page.DUES -> Payments(rows, closed || book.busy) { payment = it }
                        Page.HISTORY -> HistoryPanel(book, month, pickFile) { confirmation = it }
                        Page.TARGETS -> Targets(rows) { group = Group.GOAL; page = Page.DETAILS }
                        Page.TRENDS -> Trends(filtered, month) { month = it; page = Page.MONTH }
                        Page.SEARCH -> FindEntry(filtered, groups, owner) {
                            month = it.month
                            group = it.group
                            page = Page.DETAILS
                            if (month !in book.closed) editing = it.id
                        }
                        Page.TOOLS -> Calculators()
                        Page.HEALTH -> HealthReport(rows, groups)
                        Page.XIRR -> XirrScreen()
                        Page.STORY -> MonthlyStory(rows)
                    }
                }
            }
            if (undoMonth == month && !closed && !book.busy && writing == null) {
                book.history.firstOrNull { !it.backup && it.month == month }?.let { point ->
                    TextButton({ submit(Change.Restore(month, point.id)) }, Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(R.string.wealth_undo))
                    }
                }
            }
            if (page == Page.MONTH || page == Page.DETAILS) {
                Button(onClick = {
                    when {
                        closed -> submit(Change.Reopen(month))
                        page == Page.MONTH -> quick = true
                        else -> editing = 0L
                    }
                }, enabled = !book.busy, modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp)) {
                    Icon(painterResource(if (closed) R.drawable.ic_lock else R.drawable.ic_add), null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (closed) R.string.wealth_reopen else R.string.wealth_add))
                }
            }
        }
    }
    if (draft != null && !closed) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { if (!book.busy) finishEditing() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.94f)) {
                key(draft.id, group) {
                    EntryEditor(
                        draft,
                        household,
                        book.busy,
                        { submit(Change.Save(it)) },
                        { confirmation = Change.Remove(draft) },
                        existing = filtered,
                    )
                }
            }
        }
    }
    if (page == Page.CALENDAR && eventId != null) book.rows.find { it.id == eventId }?.let { source ->
        val sourceRows = book.rows.filter { it.month == source.month }
        AlertDialog(onDismissRequest = { eventId = null },
            title = { Text(stringResource(R.string.wealth_event_source, source.month.toString()), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    EntryCard(source, true, sourceRows) {}
                    if (source.month in book.closed) {
                        Text(stringResource(R.string.wealth_closed), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                if (source.month !in book.closed) TextButton({
                    eventId = null
                    returnMonth = month
                    month = source.month
                    group = source.group
                    editing = source.id
                }) { Text(stringResource(R.string.wealth_edit)) }
            },
            dismissButton = { TextButton({ eventId = null }) { Text(stringResource(R.string.wealth_back)) } })
    }
    if (quick) ActionSheet(rows, { quick = false }, { item ->
        quick = false
        payment = item
    }) { category ->
        quick = false
        page = Page.PICK
        if (category != null) {
            group = category
            editing = 0L
        }
    }
    payment?.let { item ->
        PaymentReview(item, household, { payment = null }) {
            payment = null
            submit(Change.Save(it))
        }
    }
    confirmation?.let { action ->
        val (label, info) = when (action) {
            is Change.Backup -> R.string.wealth_backup to R.string.wealth_backup_confirm
            is Change.Restore -> R.string.wealth_restore to R.string.wealth_restore_confirm
            is Change.Copy -> R.string.wealth_copy to R.string.wealth_copy_info
            is Change.Carry -> R.string.wealth_copy to R.string.wealth_carry_confirm
            is Change.Close -> R.string.wealth_close to R.string.wealth_close_info
            else -> R.string.delete to R.string.wealth_remove
        }
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(stringResource(label), style = MaterialTheme.typography.titleLarge) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when (action) {
                is Change.Carry -> stringResource(info, action.ids.size, monthLabel)
                is Change.Close -> stringResource(info, monthLabel, money(obligations(household).sumOf { it.unpaid }))
                is Change.Remove -> stringResource(info, monthLabel, action.row.name)
                else -> stringResource(info, monthLabel)
                })
                when (action) {
                    is Change.Remove -> BalancePreview(household, action.row, null)
                    is Change.Close -> {
                        val next = action.month.plusMonths(1)
                        val plans = recurring(household, next)
                        if (plans.isNotEmpty() && next !in book.closed && book.rows.none { it.month == next }) {
                            Surface(shape = featureCardShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(action.prepareNext, { confirmation = Change.Close(action.month, it) })
                                    Text(stringResource(R.string.wealth_prepare, plans.size, next.toString()))
                                }
                            }
                            if (action.prepareNext) Text(plans.joinToString { it.name }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> Unit
                }
            } },
            confirmButton = { TextButton({ confirmation = null; submit(action) }) { Text(stringResource(label)) } },
            dismissButton = { TextButton({ confirmation = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun NavButton(icon: Int, label: Int, click: () -> Unit) {
    IconButton(click) { Icon(painterResource(icon), stringResource(label)) }
}

@Composable
private fun annual(t: Totals) = stringResource(R.string.wealth_annual, money(t.income), money(t.saved), money(t.left))

@Composable
internal fun Hint(id: Int) = HintText(stringResource(id))

@Composable
internal fun HintText(value: String) {
    Surface(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        shape = featureCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Text(
            value,
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Summary(rows: List<Entry>, review: MonthlyReview, payments: () -> Unit) {
    val totals = review.totals
    var explain by rememberSaveable { mutableStateOf(false) }
    val remaining = PlanReport(rows).available
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = featureCardShape,
        color = if (remaining < 0) colors.errorContainer else colors.primaryContainer) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(when {
                        remaining < 0 -> R.string.wealth_plan_gap
                        rows.none { it.group == Group.ACCOUNT } -> R.string.wealth_spendable
                        else -> R.string.wealth_available
                    }), style = MaterialTheme.typography.labelLarge)
                    BalanceText(kotlin.math.abs(remaining), large = true)
                }
                totals.rate?.let { SavingsRing(it) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.wealth_worth), style = MaterialTheme.typography.labelLarge)
                    BalanceText(totals.worth)
                }
                TextButton({ explain = !explain }) { Text(stringResource(if (explain) R.string.wealth_hide else R.string.wealth_how),
                    color = if (remaining < 0) colors.onErrorContainer else colors.onPrimaryContainer) }
            }
            if (explain) {
                Text(stringResource(if (rows.any { it.group == Group.ACCOUNT }) R.string.wealth_available_help
                    else R.string.wealth_spendable_help), style = MaterialTheme.typography.bodySmall)
                if (rows.any { it.group == Group.ACCOUNT }) Figure(R.string.wealth_recorded_cash, review.closingCash)
                review.worthChange?.let { Figure(R.string.wealth_month_delta, it) }
            }
            obligations(rows).firstOrNull()?.let { next ->
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().clickable(onClick = payments).heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(painterResource(R.drawable.ic_clock), contentDescription = null)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.wealth_pending, money(review.outstanding)), style = MaterialTheme.typography.titleSmall)
                        val dueDate = next.due
                        if (dueDate != null) {
                            Text(
                                stringResource(
                                    R.string.wealth_first_due,
                                    next.name,
                                    dueDate.format(DateTimeFormatter.ofPattern("d MMM")),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            Text(next.name, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Icon(painterResource(R.drawable.ic_arrow_right), contentDescription = null)
                }
            }
        }
    }
}

@Composable
private fun Categories(labels: Array<String>, rows: List<Entry>?, skipAccounts: Boolean = false, select: (Group) -> Unit) {
    Group.entries.forEach { category ->
        if (category == Group.INCOME || category == Group.ACCOUNT) {
            Text(stringResource(if (category == Group.INCOME) R.string.wealth_flow else R.string.wealth_snapshot),
                Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (skipAccounts && category == Group.ACCOUNT) return@forEach
        val items = rows?.filter { it.group == category }.orEmpty()
        TextRow(Modifier.clickable { select(category) }, icon = painterResource(category.icon()),
            text = labels[category.ordinal], endIcon = painterResource(R.drawable.ic_arrow_right),
            description = when {
                items.isEmpty() -> null
                category == Group.ACCOUNT || category == Group.GOAL -> money(items.sumOf { it.balance })
                else -> stringResource(R.string.wealth_pair, money(items.sumOf { it.actual }), money(items.sumOf { it.plan }))
            })
    }
}
