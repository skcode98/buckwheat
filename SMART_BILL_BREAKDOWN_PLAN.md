# Smart Bill Breakdown & Item-Level Tracking — Implementation Plan

Status: planning only. No production code changed yet.
Repo: `D:\Just-try\buckwheat` (Buckwheat Android app, `master`).
Baseline commit: `eff80cae` ("Unify theme surfaces and feature cards across Buckwheat").
Target: next implementation phase.

## Decision log (locked with user)

1. **One bill per expense.** Enforced by a unique index on `bill_details.parent_transaction_id`.
2. **Two entry paths:** attach while adding a new spend, or later from the saved transaction's edit action.
3. **Keep both** verified and unverified bills in search/analytics; show a verification badge and an optional "verified only" filter.
4. **Aggregate fields** for tax/discount on `BillDetail`; no separate adjustment table.
5. **Full AI fallback chain** for weak OCR: local rules → on-device LiteRT (if enabled and model already downloaded) → redacted cloud AI (if configured) → manual entry. Optimize OCR with image preprocessing, structured lines, and a retry pass.
6. **Open parent from item history opens the editor**, not a read-only view.

---

## 1. Goal and hard invariants

### Goal
Let a user attach a receipt/bill image while creating a new expense or later editing an existing one, OCR it, review/edit the extracted merchant, date, total, items, quantities and prices, assign item categories, save the breakdown as child records, and browse/search/analyse items independently of the existing expense reports.

### Non-negotiable invariants
1. **The parent `transactions` row remains the only financial source of truth.**
   - Dashboard totals, daily/monthly spend, account balances, available balance, budgets, income/expense arithmetic and every existing analytics query keep reading only `transactions` / `archived_transactions`.
2. **Bill items are never transactions.** No bill code may call `SpendsRepository.addSpent`, `editSpent`, `removeSpent`, `setBudget`, or write to `transactions` except the single parent-identity repair described in §5.6.
3. **Editing an item never changes the parent amount.** The parent `Transaction.value` is read-only from the bill feature.
4. **Totals may disagree.** If `sum(items) + tax - discount != parent amount`, show a reconciliation warning and let the user review it. Never silently adjust either side.
5. **OCR is never trusted silently.** Extracted values always go through a review screen with confidence hints and manual entry.
6. **No new permissions and no unnecessary dependencies.** Reuse ML Kit OCR from `:ocr`, Room, Hilt, Compose, existing category/currency/date utilities. Do not add Coil (declared in the version catalog but unused).
7. **Do not edit files owned by other sessions.** The repo is currently dirty; see §3.

### Out of scope for this phase
- Creating a new expense directly from an OCR total. OCR never creates the parent; the normal editor saves it, then the bill attaches.
- Multiple receipts per one parent transaction (one bill per expense in this phase).
- Splitting the parent transaction across categories or accounts.
- Replacing ML Kit with a different OCR engine (would need a new dependency and approval).
- Receipt image backup/export (JSON backup carries bill rows, not image bytes).

---

## 2. Existing architecture to build on (verified)

- Modules: `:app`, `:ocr`, `:llm`.
- App package root: `com.danilkinkin.buckwheat`.
- Room database lives in `di/DatabaseModule.kt`, version **23**, `exportSchema = true`.
  - Entities: `Transaction`, `SavedTag`, `SavedCategory`, `BudgetPeriod`, `ArchivedTransaction`, `RecurringTemplate`, `SavingsGoal`, `AgentConversation`, `AgentMessage`, `AgentArtifact`, `PendingCapture`, `Account`.
  - Manual migrations are top-level `Migration` objects in `MANUAL_MIGRATIONS`; auto migrations are declared in `@Database(autoMigrations = [...])`.
  - Schemas are exported to `app/schemas/com.danilkinkin.buckwheat.di.DatabaseModule/<version>.json` and exposed to the test source set.
- `Transaction` (`data/entities/Transaction.kt`): `uid: Int` auto-generated PK, `type`, `value: BigDecimal`, `date: Date`, `comment`, `category: String?`, `accountId`, `toAccountId`, `isBudgetMarker`.
  - **`uid` is not stable across edit**: `SpendsRepository.editSpent` deletes the old row and inserts a new one. This is the main integration hazard.
- `SpendsRepository` (`di/SpendsRepository.kt`) owns budget counters, transaction writes, period rollover and account-balance inputs.
- Navigation is bottom-sheet based: no nav graph, no tab bar. Sheets are registered in `home/BottomSheets.kt`; each screen has a `const val *_SHEET` name; `AppViewModel.openSheet(PathState(name, args))` opens and `state.hide()` closes.
- OCR: `:ocr` exposes `recognizeTextFromUri(context, uri)` / `recognizeTextFromBitmap(bitmap)` (ML Kit Latin text recognition).
- Existing receipt parser: `screenshotimport/ScreenshotSpendImport.kt` already exposes internal helpers we can reuse:
  - `normalizeOcrText`, `fixOcrDigitConfusables`, `parseScreenshotAmount`, `findDateInText`.
- Categories: `SpendCategory` enum (`TRAVEL`, `HEALTH`, `ENTERTAINMENT`, `BILLS`, `TRANSPORT`, `SHOPPING`, `FOOD`, `OTHER`) plus user-created `SavedCategory`. `Transaction.category` stores the category **name**, not an id. Item categories should follow the same convention.
- Category helpers: `offlineClassify`, `offlineCategoryOrNull`, `emojiFor`, `categoryKey`.
- Reusable UI: `base/EmptyState.kt`, `base/ErrorState.kt`, `base/SheetHeading.kt`, `history/TimelineRow.kt`, `history/SpentItemActions.kt`, `editor/category/CategorySelectorSheet.kt`.
- Money formatting: `data/ExtendCurrency`, `util/numberFormat`, `util/prettyDate`.
- Tests: JUnit4; Robolectric available; Room migration tests in `app/src/test/.../di/DatabaseMigrationTest.kt`; Compose resources enabled for unit tests.

---

## 3. Working-tree safety

At planning time many files are modified or untracked by other sessions. **Never edit them.**

Dirty / other-owned (do not touch):
- `MainActivity.kt`
- `agent/settings/ChatScreen.kt`, `agent/settings/LocalAiSettingsScreen.kt`
- `base/SheetHeading.kt`
- `capture/PendingCapturesSheet.kt`
- `editor/toolbar/EditorToolbar.kt`
- `home/MainScreen.kt`
- `keyboard/Keyboard.kt`, `keyboard/KeyboardButton.kt`
- `patterns/PatternsSheet.kt`
- `screenshotimport/ScreenshotImportSheet.kt`
- `settings/AccountsSheet.kt`, `CategoriesManagementSheet.kt`, `CategoryCapsSheet.kt`, `GoalsSheet.kt`, `PastPeriodsSheet.kt`, `PeriodDetailSheet.kt`, `RecurringPaymentsSheet.kt`, `SearchHistorySheet.kt`, `Settings.kt`, `TagsManagementSheet.kt`, `ThemeSwitcher.kt`, `VoiceAiSettingsSheet.kt`
- `statementimport/StatementImportSheet.kt`
- `ui/Theme.kt`, `ui/Typography.kt`
- `res/values/strings.xml`

Untracked: `settings/AppearancePanel.kt`, `settings/ProfileSummary.kt`, `settings/SettingsGroup.kt`, `ui/Appearance.kt`, `res/drawable/ic_amount_filter.xml`, several tests.

Because `res/values/strings.xml` is dirty, **all new strings go in a new file** `app/src/main/res/values/strings_bill.xml`.

---

## 4. Architecture overview

```
Receipt image (camera/gallery)
        │
        ▼
BillImagePreprocessor (EXIF upright, sampled, contrast retry)
        │
        ▼
ReceiptTextRecognizer ── ML Kit OCR (:ocr, structured lines) ──► OcrDocument (memory only)
        │
        ▼
BillOcrParser (rules) ──► BillDraft ──► BillCategorySuggester
        │ weak fields?
        ▼
on-device LiteRT AI (opt-in, downloaded) → redacted cloud AI (configured) → manual
        │
        ▼
BillBreakdownViewModel ──► Review UI
        │
        ├─ new expense: PendingBillDraftStore ──► attach after SpendsViewModel.addSpent
        ▼
BillRepository ── Room transaction ──► bill_details + bill_items
        │                              (logical parent link; items FK to bill)
        ▼
Item search / item analytics (read-only joins; never feed expense totals)
```

Layer boundaries:
- `BillRepository` may **read** `TransactionDao.getById` for reconciliation; it must not inject `SpendsRepository` or call any transaction write.
- Financial isolation is structural: all existing financial queries only touch `transactions` / `archived_transactions`; bill tables are separate and are never joined by existing code.

---

## 5. Data model and database changes

### 5.1 New package

`app/src/main/java/com/danilkinkin/buckwheat/billbreakdown/`
```
data/       BillDetail.kt, BillItem.kt, BillEnums.kt, BillDetailDao.kt, BillItemDao.kt,
            BillRepository.kt, BillImageStore.kt, BillSearchFilters.kt, BillAnalytics.kt
di/         BillModule.kt
ocr/        BillDraft.kt, BillOcrParser.kt, BillReceiptScanner.kt, ReceiptTextRecognizer.kt
ui/         BillBreakdownSheet.kt, BillReviewScreen.kt, BillItemRow.kt, BillCategoryMenu.kt,
            BillReconciliationBanner.kt, ReceiptPreviewDialog.kt,
            BillItemSearchSheet.kt, BillAnalyticsSheet.kt
BillBreakdownViewModel.kt, BillHistoryViewModel.kt, BillAnalyticsViewModel.kt
util/       BillReconciliation.kt, BillCategorySuggester.kt
```

### 5.2 `BillDetail` entity (`bill_details`)

```kotlin
@Entity(
    tableName = "bill_details",
    indices = [Index(value = ["parent_transaction_id"], unique = true)],
)
data class BillDetail(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "parent_transaction_id") val parentTransactionId: Int,
    @ColumnInfo(name = "merchant_name") val merchantName: String? = null,
    @ColumnInfo(name = "bill_date") val billDate: Date,
    @ColumnInfo(name = "receipt_image_path") val receiptImagePath: String? = null,
    @ColumnInfo(name = "ocr_status") val ocrStatus: String = BillOcrStatus.MANUAL.name,
    @ColumnInfo(name = "verification_status") val verificationStatus: String =
        BillVerificationStatus.UNVERIFIED.name,
    val subtotal: BigDecimal? = null,
    @ColumnInfo(name = "tax_total") val taxTotal: BigDecimal? = null,
    @ColumnInfo(name = "discount_total") val discountTotal: BigDecimal? = null,
    @ColumnInfo(name = "extracted_total") val extractedTotal: BigDecimal? = null,
    @ColumnInfo(name = "created_at") val createdAt: Date = Date(),
    @ColumnInfo(name = "updated_at") val updatedAt: Date = Date(),
)
```

Notes:
- `parent_transaction_id` is a **logical FK** (indexed, validated in `BillRepository`), not a SQLite FK: `transactions.uid` is regenerated by `editSpent`, and `ON DELETE CASCADE` would silently destroy bills during a normal edit. See §5.6.
- `receiptImagePath` is **relative** (`bills/<uuid>.jpg`) so it survives app-data path changes.
- `extractedTotal` is the OCR/receipt total, **not** the parent transaction amount. The parent amount is never copied into this table.
- One bill per parent transaction is enforced by the unique index. Re-scanning an attached expense prompts "Replace existing bill?".

### 5.3 `BillItem` entity (`bill_items`)

```kotlin
@Entity(
    tableName = "bill_items",
    foreignKeys = [ForeignKey(
        entity = BillDetail::class,
        parentColumns = ["id"],
        childColumns = ["bill_detail_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("bill_detail_id"), Index("item_name"), Index("category")],
)
data class BillItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "bill_detail_id") val billDetailId: Long,
    @ColumnInfo(name = "item_name") val itemName: String,
    val category: String? = null,          // SpendCategory.name or SavedCategory.name
    val quantity: BigDecimal = BigDecimal.ONE,
    @ColumnInfo(name = "unit_price") val unitPrice: BigDecimal,
    @ColumnInfo(name = "line_total") val lineTotal: BigDecimal,
    @ColumnInfo(name = "confidence_score") val confidenceScore: Double = 1.0,
    @ColumnInfo(name = "is_edited") val isEdited: Boolean = false,
    val position: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Date = Date(),
)
```

`category` intentionally mirrors `Transaction.category` (name string), not `SavedCategory.id`: backup/restore and category renames behave exactly like existing transactions, and `SpendCategory` has no DB id.

### 5.4 Enums (`BillEnums.kt`)

```kotlin
enum class BillOcrStatus { PENDING, PROCESSING, SUCCEEDED, FAILED, MANUAL }
enum class BillVerificationStatus { UNVERIFIED, NEEDS_REVIEW, VERIFIED }
```

Stored as `String` (same style as `Transaction.category`) to avoid adding enum converters to `RoomConverters`.

### 5.5 Database version 24

Modify `di/DatabaseModule.kt`:
- `version = 24`
- Add `BillDetail::class`, `BillItem::class` to `entities`
- Add abstract accessors `billDetailDao()`, `billItemDao()`
- Add `val Migration23to24: Migration` to `MANUAL_MIGRATIONS` (manual, not auto: new tables with FKs and indices)

Migration SQL shape (must match the exported Room schema exactly; generate `24.json` with KSP and validate, do not trust hand-written SQL):

```sql
CREATE TABLE IF NOT EXISTS `bill_details` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
  `parent_transaction_id` INTEGER NOT NULL,
  `merchant_name` TEXT,
  `bill_date` INTEGER NOT NULL,
  `receipt_image_path` TEXT,
  `ocr_status` TEXT NOT NULL,
  `verification_status` TEXT NOT NULL,
  `subtotal` TEXT,
  `tax_total` TEXT,
  `discount_total` TEXT,
  `extracted_total` TEXT,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS `index_bill_details_parent_transaction_id`
  ON `bill_details` (`parent_transaction_id`);

CREATE TABLE IF NOT EXISTS `bill_items` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
  `bill_detail_id` INTEGER NOT NULL,
  `item_name` TEXT NOT NULL,
  `category` TEXT,
  `quantity` TEXT NOT NULL,
  `unit_price` TEXT NOT NULL,
  `line_total` TEXT NOT NULL,
  `confidence_score` REAL NOT NULL,
  `is_edited` INTEGER NOT NULL,
  `position` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  FOREIGN KEY(`bill_detail_id`) REFERENCES `bill_details`(`id`)
    ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS `index_bill_items_bill_detail_id` ON `bill_items` (`bill_detail_id`);
CREATE INDEX IF NOT EXISTS `index_bill_items_item_name` ON `bill_items` (`item_name`);
CREATE INDEX IF NOT EXISTS `index_bill_items_category` ON `bill_items` (`category`);
```

`Date` is stored as INTEGER millis and `BigDecimal` as TEXT via existing `RoomConverters`.

### 5.6 Parent identity repair on edit (critical)

`transactions.uid` is regenerated by `SpendsRepository.editSpent` (delete + insert), and the `!bothToday` branch goes through `removeSpent` + `addSpent`. A SQLite `ON DELETE CASCADE` from `bill_details` to `transactions` would silently delete the bill during a normal edit; `ON DELETE NO ACTION` would make the edit fail. Therefore the parent link is a **logical FK**: indexed, validated on write, maintained by the repository, and cleaned by `pruneOrphans()`.

Required changes:
1. `TransactionDao.insert` already returns the new row id. Assign it back in `SpendsRepository.addSpent`:
   `newTransaction.uid = transactionDao.insert(newTransaction).toInt()` in both insert branches.
2. Add `BillDetailDao.reparent(oldUid, newUid, now)` and `reparentById(billId, newUid, now)`.
3. In the two direct delete+insert branches (`oldOutside && newOutside`, and `bothToday`), replace the two DAO calls with:
   ```kotlin
   database.withTransaction {
       val newUid = transactionDao.insert(newTransaction).toInt()
       billDetailDao.reparent(oldUid = oldTransaction.uid, newUid = newUid, now = Date())
       transactionDao.deleteById(oldTransaction.uid)
       newTransaction.uid = newUid
   }
   ```
   Counters and notification code stay exactly where they are.
4. In the `!bothToday` branch, capture the bill before removal, then reparent after `addSpent`:
   ```kotlin
   val bill = billDetailDao.getByParentNow(oldTransaction.uid)
   removeSpent(oldTransaction, silent = true)
   addSpent(newTransaction)
   if (bill != null && newTransaction.uid != 0) {
       billDetailDao.reparentById(bill.id, newTransaction.uid, Date())
   }
   ```
5. `undoRemoveSpent` should reparent the surviving bill from the old uid to the newly inserted uid when possible; otherwise `pruneOrphans()` cleans it later.
6. `BillRepository.pruneOrphans()` deletes `bill_details` whose `parent_transaction_id` has no `transactions.uid` row, and deletes their receipt files. It runs when the bills/items UI opens and after explicit bill deletion.

- The unique index on `parent_transaction_id` guarantees one bill per parent; a reparent collision rolls the DB transaction back.
- Existing budget-counter updates stay exactly where they are. Financial arithmetic is untouched.
- Inject `DatabaseModule` and `BillDetailDao` into `SpendsRepository` (both are provided by `di/AppModule.kt`; `DatabaseModule` is already provided as an injectable singleton).
- Update every manual `SpendsRepository` construction in tests/fakes.

Edge case: if the process dies between parent deletion and reparenting, the bill is orphaned (not silently destroyed). `pruneOrphans()` removes it with its receipt on the next bills screen. This window is documented and covered by a repository test. `bill_items` keeps a real FK to `bill_details` with `ON DELETE CASCADE`.

### 5.7 Receipt image storage

`BillImageStore`:
- `stage(uri): File` copies a picked image into `cacheDir/bills/` for OCR.
- `persist(stagedFile): String` copies it to `filesDir/bills/<uuid>.jpg`, returns the relative path, and leaves the staged cache file in place until the DB save succeeds.
- `resolve(relativePath): File?`, `exists(relativePath): Boolean`.
- `delete(relativePath)`.
- `pruneOrphans(knownPaths: Set<String>)` deletes files under `filesDir/bills` not referenced by the DB.
- `pruneOrphans` runs when the Bills/items screen opens and after bill deletion. A crash can leave an unreferenced image; it is harmless and cleaned next time.
- FileProvider already exposes `files-path` and `cache-path`, so preview/sharing needs no manifest permission change.
- During implementation check manifest backup rules and exclude `files/bills` from cloud backup if backup is enabled (privacy: receipts may contain card fragments).

### 5.8 Backup / restore

- `BackupData` gets trailing defaulted fields `billDetails: List<BillDetail> = emptyList()` and `billItems: List<BillItem> = emptyList()`; old backups stay parseable (same pattern as `accounts`).
- Export preserves `BillDetail.id`, `BillItem.billDetailId` and `parentTransactionId`.
- Restore order: wipe `bill_items` → `bill_details` → existing tables; insert accounts/budget periods/transactions first, then `bill_details`, then `bill_items`.
- Validate every `parentTransactionId` exists before inserting; abort the whole restore atomically with a clear error if not.
- Receipt image bytes are not in the backup. A restored bill keeps its relative path; if the file is missing the UI shows a placeholder instead of crashing.
- Round-trip test: export → wipe → restore → bill/items/search results identical.

---

## 6. DAOs and repository

### 6.1 `BillDetailDao`

```kotlin
@Query("SELECT * FROM bill_details WHERE parent_transaction_id = :uid LIMIT 1")
suspend fun getByParentNow(uid: Int): BillDetail?

@Query("SELECT * FROM bill_details WHERE parent_transaction_id = :uid LIMIT 1")
fun getByParent(uid: Int): Flow<BillDetail?>

@Query("UPDATE bill_details SET parent_transaction_id = :newUid, updated_at = :now WHERE parent_transaction_id = :oldUid")
suspend fun reparent(oldUid: Int, newUid: Int, now: Date)

@Query("SELECT receipt_image_path FROM bill_details WHERE receipt_image_path IS NOT NULL")
suspend fun allReceiptPaths(): List<String>

// insert/update/upsert, deleteById, deleteByParentUids, getAll
```

### 6.2 `BillItemDao`

```kotlin
@Query("SELECT * FROM bill_items WHERE bill_detail_id = :billId ORDER BY position")
fun itemsFor(billId: Long): Flow<List<BillItem>>

// Search result POJO: item + merchant/date/parent/receipt/verification
data class BillItemRow(
    @Embedded val item: BillItem,
    @ColumnInfo(name = "merchant_name") val merchantName: String?,
    @ColumnInfo(name = "bill_date") val billDate: Date,
    @ColumnInfo(name = "parent_transaction_id") val parentTransactionId: Int,
    @ColumnInfo(name = "receipt_image_path") val receiptImagePath: String?,
    @ColumnInfo(name = "verification_status") val verificationStatus: String,
)

@Query("""
    SELECT bi.*, bd.merchant_name, bd.bill_date, bd.parent_transaction_id,
           bd.receipt_image_path, bd.verification_status
    FROM bill_items bi
    INNER JOIN bill_details bd ON bd.id = bi.bill_detail_id
    WHERE (:query = '' OR bi.item_name LIKE '%' || :query || '%' ESCAPE '\')
      AND (:merchant = '' OR bd.merchant_name LIKE '%' || :merchant || '%' ESCAPE '\')
      AND (:start IS NULL OR bd.bill_date >= :start)
      AND (:end IS NULL OR bd.bill_date <= :end)
      AND (:filterCategories = 0 OR bi.category IN (:categories))
    ORDER BY bd.bill_date DESC, bi.position ASC
    LIMIT :limit OFFSET :offset
""")
fun search(...): Flow<List<BillItemRow>>

@Query("""
    SELECT bi.*, bd.merchant_name, bd.bill_date, bd.parent_transaction_id,
           bd.receipt_image_path, bd.verification_status
    FROM bill_items bi
    INNER JOIN bill_details bd ON bd.id = bi.bill_detail_id
    WHERE bd.bill_date BETWEEN :start AND :end
    ORDER BY bd.bill_date DESC, bi.position ASC
""")
fun analyticsRows(start: Date, end: Date): Flow<List<BillItemRow>>

@Query("SELECT DISTINCT merchant_name FROM bill_details WHERE merchant_name IS NOT NULL AND merchant_name <> '' ORDER BY merchant_name")
fun merchants(): Flow<List<String>>

@Query("SELECT DISTINCT category FROM bill_items WHERE category IS NOT NULL AND category <> '' ORDER BY category")
fun usedCategories(): Flow<List<String>>
```

Add `escapeLike(String)` in `BillSearchFilters.kt` (escape `\`, `%`, `_`), mirroring `TransactionDao.searchByComment`.

For analytics, return raw `BillItemRow` rows in a date range and aggregate in Kotlin with `BigDecimal` (SQLite `SUM` on TEXT money would coerce to REAL and lose precision):

```kotlin
fun categoryTotals(rows: List<BillItemRow>): List<BillCategoryTotal>
fun frequentItems(rows: List<BillItemRow>, limit: Int): List<FrequentItem>
fun merchantTotals(rows: List<BillItemRow>): List<BillMerchantTotal>
fun monthlyTotals(rows: List<BillItemRow>): List<BillMonthTotal>
```

### 6.3 `BillRepository`

```kotlin
@Singleton
class BillRepository @Inject constructor(
    private val db: DatabaseModule,
    private val billDetailDao: BillDetailDao,
    private val billItemDao: BillItemDao,
    private val transactionDao: TransactionDao, // read-only use
    private val imageStore: BillImageStore,
)
```

API:
- `fun billFor(transactionUid: Int): Flow<BillWithItems?>`
- `suspend fun parent(transactionUid: Int): Transaction?` (read-only)
- `suspend fun saveDraft(transactionUid: Int, draft: BillDraft, stagedImage: File?, verified: Boolean): Result<Long>`
- `suspend fun replaceDraft(...)`
- `suspend fun addItem(billId: Long, draft: BillItemDraft): Result<Long>`
- `suspend fun updateItem(item: BillItem): Result<Unit>`
- `suspend fun deleteItem(itemId: Long): Result<Unit>`
- `suspend fun setCategory(itemId: Long, category: String?)`
- `suspend fun markVerified(billId: Long)`
- `suspend fun deleteBill(billId: Long)`
- `suspend fun pruneOrphanReceipts()`
- `fun search(filters: BillSearchFilters): Flow<List<BillItemRow>>`
- `fun analytics(range: DateRange): Flow<List<BillItemRow>>`

Validation:
- Parent must exist and `type == SPENT`.
- `lineTotal >= 0`, `quantity > 0`, `unitPrice >= 0`, non-blank item name.
- `saveDraft` persists the staged image first, then runs `db.withTransaction { insert bill + items }`; if the DB write fails it deletes the persisted image and keeps the staged cache file for retry.
- Updating any item sets `bill_details.updated_at` and `verification_status = NEEDS_REVIEW` unless the user explicitly re-verifies.
- Deleting a bill deletes its image after the DB commit.

---

## 7. OCR and parsing

### 7.1 OCR pipeline and recognizer abstraction

`:ocr` additions (keep the existing functions untouched):

```kotlin
data class OcrLine(
    val text: String,
    val left: Int, val top: Int, val right: Int, val bottom: Int,
)
data class OcrDocument(val lines: List<OcrLine>) {
    val flatText: String get() = lines.joinToString("\n") { it.text }
}
suspend fun recognizeDocumentFromBitmap(bitmap: Bitmap): OcrDocument
```

`recognizeDocumentFromBitmap` uses ML Kit `Text.TextBlock` / `Text.Line` bounding boxes. Geometry lets the bill parser pair an item name with the amount in the same row/column far more reliably than flat text.

App side:

```kotlin
fun interface ReceiptTextRecognizer {
    suspend fun recognize(bitmap: Bitmap): OcrDocument
}

class MlKitReceiptTextRecognizer @Inject constructor(
    @ApplicationContext private val context: Context,
) : ReceiptTextRecognizer { /* calls recognizeDocumentFromBitmap */ }
```

`BillImagePreprocessor`:
- Decode a sampled bitmap (max long edge ~2000 px) with `BitmapFactory`.
- Apply EXIF orientation (`android.media.ExifInterface` on the file path; no new dependency).
- Pass 1: upright original.
- Pass 2 only when pass 1 is weak (`< 40` chars, no money token, or no item-like line): contrast-enhanced grayscale + ~1.5x upscale.
- Return the better document by score (line count, money-token count, item-like lines). Recycle discarded bitmaps.
- Processed bitmaps are never stored.

`BillModule` (`@Module @InstallIn(SingletonComponent::class)`) binds `ReceiptTextRecognizer` to `MlKitReceiptTextRecognizer`. Unit tests inject a fake recognizer; no instrumented OCR test is required.

### 7.2 `BillOcrParser` (pure Kotlin, no Android)

Input: raw OCR text, fallback merchant (parent comment), fallback date (parent date), parent category.
Output:

```kotlin
data class BillDraft(
    val merchantName: String?,
    val billDate: Date,
    val extractedTotal: BigDecimal?,
    val subtotal: BigDecimal?,
    val taxTotal: BigDecimal?,
    val discountTotal: BigDecimal?,
    val items: List<BillItemDraft>,
    val warnings: List<BillParseWarning>,
)

data class BillItemDraft(
    val tempId: String = UUID.randomUUID().toString(),
    val itemName: String,
    val quantity: BigDecimal = BigDecimal.ONE,
    val unitPrice: BigDecimal,
    val lineTotal: BigDecimal,
    val suggestedCategory: String?,
    val confidenceScore: Double,
    val aiAssisted: Boolean = false,
)

enum class BillParseWarning { NO_ITEMS, NO_TOTAL, NO_DATE, NO_MERCHANT, AMBIGUOUS_PRICE, ITEM_SUM_MISMATCH }
```

Algorithm:
1. `normalizeOcrText(raw)`, then `fixOcrDigitConfusables` line by line.
2. Classify lines:
   - summary/tax/discount/payment/change/balance/header/footer via bill-specific regexes;
   - item lines: at least one money token and a non-numeric name.
3. Total: prefer the last strong label (`GRAND TOTAL`, `TOTAL`, `AMOUNT PAID`, `NET PAYABLE`, `BILL TOTAL`); ignore `SUBTOTAL`. Fallback: largest plausible money value.
4. Tax: `CGST`, `SGST`, `IGST`, `GST`, `VAT`, `TAX`, `SERVICE CHARGE`. Discount: `DISCOUNT`, `COUPON`, `OFFER`, `SAVINGS` (store absolute value).
5. Item price: last money token on the line is the line total. Patterns `qty @ unit total`, `qty x unit`, `2 x 50`, `2*50` are recognised; otherwise quantity = 1.
6. If quantity > 1: `unitPrice = lineTotal / quantity` rounded HALF_UP to 2 decimals; keep the explicit unit price when present and warn if it disagrees.
7. Reject blank/pure-numeric names, header/footer lines, zero/negative prices, and exact duplicate consecutive OCR lines.
8. Merchant: first meaningful non-address, non-phone, non-GST line; fallback to the parent transaction comment.
9. Date: first date found (reuse `findDateInText`); fallback to the parent date.
10. Confidence: start 0.9 for name+price; −0.2 when quantity is inferred; −0.15 for very short names; −0.2 when several money candidates were ambiguous; clamp 0.1..1.0. OCR status is separate.
11. Category suggestion (`BillCategorySuggester`, pure):
    - exact/contains match against custom category names;
    - `offlineCategoryOrNull(itemName)`;
    - parent category as a fallback;
    - otherwise `null` (UI shows "Other").
12. Warnings: no items, no total, no date, no merchant, ambiguous price, item sum mismatch.

No raw OCR text is persisted. Logs must not print receipt text.

### 7.3 `BillReceiptScanner` and AI fallback chain

```kotlin
enum class BillScanSource { RULES, LOCAL_AI, CLOUD_AI, MIXED, FAILED }

data class BillScanOutcome(
    val draft: BillDraft?,
    val source: BillScanSource,
    val warnings: List<BillParseWarning>,
    val aiError: String? = null,
)

class BillReceiptScanner @Inject constructor(
    private val preprocessor: BillImagePreprocessor,
    private val recognizer: ReceiptTextRecognizer,
    private val parser: BillOcrParser,
    private val localAi: BillLocalAiParser,
    private val cloudAi: BillCloudAiParser,
) {
    suspend fun scan(
        uri: Uri,
        fallbackMerchant: String?,
        fallbackDate: Date,
        parentCategory: String?,
    ): BillScanOutcome
}
```

Flow:
1. Preprocess and OCR (§7.1). If no text: try the fallback chain with empty text? No — return `FAILED` with manual entry.
2. Rule parser → `BillDraft`.
3. Decide whether AI is needed: no items, no total, or low average confidence (`< 0.5`).
4. **On-device LiteRT** (`BillLocalAiParser`): only when AI Intelligence is enabled and the model is already downloaded. Never download. Reuse the `ScreenshotLocalAiEntryPoint` pattern (`LocalLlmEngine`, `ModelStore`, `SettingsRepository`), `maxOutputTokens = 1024`, temperature `0.1`, timeout `120s`.
5. **Redacted cloud AI** (`BillCloudAiParser`): only if local AI was unavailable or failed, and the provider is configured. Call `redactSensitiveText(ocr.flatText)` first, cap at 5000 chars, then `callAi(context, systemPrompt, userPrompt)`. `callAi` already respects the AI Intelligence master toggle and provider routing/fallback.
6. **Manual** if all layers fail: open an empty draft with parent merchant/date/category.

AI prompt contract (same for local and cloud):

```
You extract receipt data. Reply with ONLY JSON:
{"merchant":null,"date":"YYYY-MM-DD","total":null,"tax":null,"discount":null,
 "items":[{"name":"...","quantity":"1","unitPrice":"...","lineTotal":"..."}]}
Use null when unknown. Never invent prices. All amounts are positive decimals.
```

Parse with the existing `extractModelContent` / `extractJsonContent`, validate every number with `BigDecimal`/`parseScreenshotAmount`, and drop invalid records.

Merge rules:
- Rule draft is the base. AI fills only null merchant/date/total/tax/discount.
- If rules found no items, use AI items (confidence `0.6`, `aiAssisted = true`).
- If rules found items, keep them and append AI items whose normalized name is not already present; mark appended items `aiAssisted = true`.
- Recompute warnings and reconciliation after merge. AI never marks a bill verified.

Privacy and failure rules:
- The image never leaves the device.
- Cloud fallback sends only redacted OCR text, never the image or file path.
- No raw OCR or AI response is persisted or logged.
- Every failure is non-blocking: the review screen still opens with manual entry.
- The UI shows the source ("Parsed on device", "AI assisted", etc.) so the user knows what to trust.

---

## 8. Reconciliation

`util/BillReconciliation.kt`:

```kotlin
enum class ReconciliationStatus { EMPTY, MATCHED, MISMATCH }

data class BillReconciliation(
    val parentAmount: BigDecimal,
    val itemsTotal: BigDecimal,
    val taxTotal: BigDecimal,
    val discountTotal: BigDecimal,
    val expectedTotal: BigDecimal, // items + tax - discount
    val difference: BigDecimal,   // parent - expected
    val status: ReconciliationStatus,
)

fun reconcile(
    parentAmount: BigDecimal,
    items: List<BillItem>,
    tax: BigDecimal?,
    discount: BigDecimal?,
): BillReconciliation
```

- `MATCHED` when `abs(difference) <= 0.01` after scaling to 2 decimals.
- The function is pure and returns a value only; it cannot mutate the parent.
- UI: matched → green/primary status row ("Items match the expense"); mismatch → warning card with `parent`, `items + adjustments`, `difference`, and actions:
  - "Review items" (stay)
  - "Open expense" (opens the existing editor; the user may change the parent there)
  - "Save anyway" (allowed; sets `NEEDS_REVIEW`)
- Empty items → neutral prompt to add items or enter manually.

---

## 9. UI and navigation

### 9.1 Sheet names and registration

New constants beside their screens:
- `BILL_BREAKDOWN_SHEET = "billBreakdown"` (arg `transactionUid: Int`)
- `BILL_ITEM_SEARCH_SHEET = "billItemSearch"` (optional `initialQuery`, `merchant`, `category`)
- `BILL_ANALYTICS_SHEET = "billItemAnalytics"`

Register all three in `home/BottomSheets.kt` with `BottomSheetWrapper(name = ...) { state -> ... }`, reading `state.args[...]` and closing with `state.hide()` exactly like existing sheets.

### 9.2 Entry points (clean files only)

1. **Transaction row** (`history/SpentItemActions.kt` + `history/DayCard.kt` + `history/History.kt`)
   - Add `onOpenBill: (() -> Unit)? = null` to `SpentItemActions`.
   - Add a dropdown item "Bill breakdown" with a receipt icon, only for `TransactionType.SPENT`.
   - `History` passes `onOpenBill = { appViewModel.openSheet(PathState(BILL_BREAKDOWN_SHEET, mapOf("transactionUid" to transaction.uid))) }`.
2. **Editor: both new and existing expense** (`editor/Editor.kt`, `editor/EditorViewModel.kt`, `data/SpendsViewModel.kt`)
   - Add a compact receipt icon next to `CategorySelector()` / `AccountSelector()`.
   - Use `appViewModel: AppViewModel = viewModel()` default parameter so `MainScreen` (dirty) needs no change.
   - **Existing expense:** opens `BILL_BREAKDOWN_SHEET` with `transactionUid`; save writes bill immediately.
   - **New expense:** opens `BILL_BREAKDOWN_SHEET` in `pendingMode = true`. The user scans/reviews, then taps **Attach to expense**. The draft goes into `PendingBillDraftStore` (in-memory singleton) and the sheet closes. When `SpendsViewModel.addSpent` finishes and `SpendsRepository.addSpent` has assigned `transaction.uid`, the ViewModel calls `billRepository.saveDraft(uid, draft, stagedImage, verified)` and clears the store.
   - `EditorViewModel.startCreatingSpent()` / `startEditingSpent()` / `resetEditingSpent()` clear the pending store so a cancelled expense never attaches an old bill.
   - If the expense save fails, the pending draft stays for retry. If the process dies before the expense is saved, the in-memory draft is lost (documented; no bill is half-written).
3. **Wallet** (`wallet/Wallet.kt`)
   - Add one `ButtonRow` "Bills & items" (receipt icon) that opens `BILL_ITEM_SEARCH_SHEET`.
   - The search sheet header has an analytics icon that opens `BILL_ANALYTICS_SHEET`.
   - This is the main discoverable entry point and avoids the dirty `Settings.kt`.

### 9.3 `BillBreakdownSheet`

Stages:
```kotlin
enum class BillStage { IDLE, PROCESSING, REVIEW, PENDING_SAVE, SAVED, ERROR }
```

- `IDLE` (no existing bill): heading with parent merchant/amount; two large native actions: **Scan bill** (camera) and **Upload receipt** (gallery). Uses `ActivityResultContracts.TakePicture` / `GetContent`, same as the existing screenshot import (no camera permission needed).
- `PROCESSING`: progress indicator + "Reading receipt…"; cancel returns to IDLE and deletes the staged cache file. Show the current fallback stage ("Reading on device", "Trying AI…") without exposing model internals.
- `REVIEW`: 
  - editable merchant and bill date;
  - receipt thumbnail (tap → `ReceiptPreviewDialog`);
  - extracted total/tax/discount fields;
  - scan-source chip (`Parsed on device`, `AI assisted`, `Manual`);
  - item list: name, qty, unit price, line total, category chip, confidence hint, edit/delete;
  - "Add item" row;
  - reconciliation banner;
  - `pendingMode`: **Attach to expense**; otherwise **Save** / **Save & verify** / **Discard**.
- `PENDING_SAVE`: "Bill ready. It will attach when you save the expense."
- `SAVED`: success message, "Done" and "View items".
- `ERROR`: `ErrorState` with Retry and "Enter manually" (creates an empty draft with parent merchant/date/category).

Existing bill: opens directly in REVIEW with saved items and status; a "Re-scan" action asks to replace.

Visual language:
- `SheetHeading`, `LocalBottomSheetScrollState` top padding.
- Cards: `surface`/`surfaceVariant`, `RoundedCornerShape` matching existing cards (~20.dp), subtle `HorizontalDivider`.
- Amount badge: rounded `surfaceVariant` pill, monospace-ish right-aligned amount using `numberFormat`/`ExtendCurrency`.
- Category icon: reuse `TimelineRail`-style 28.dp emoji circle with `timelinePaletteFor`-equivalent color; no new palette.
- Primary/status green comes from `MaterialTheme.colorScheme.primary`; mismatch uses `errorContainer` / `error`.
- `EmptyState` and `ErrorState` reuse.
- No new animations beyond existing `AnimatedVisibility`; no gradients, no oversized dashboard cards.

### 9.4 `BillItemSearchSheet`

- Search text field (follow `SearchHistorySheet` field styling).
- Filter row: category chips (horizontal scroll), merchant dropdown, date range pills opening the existing Material date picker (or a compact `DatePickerDialog`).
- Result list grouped by purchase date:
  - item name + merchant;
  - category emoji/label and amount badge;
  - receipt indicator when an image exists;
  - tap → `BillItemDetailDialog`: full item info, receipt preview, "Open expense".
- "Open expense": `editorViewModel.startEditingSpent(parent)` then close the sheet. If the parent was deleted, show "Expense no longer available" and disable.
- Empty state: no saved items / no matches; clear filters action.
- Pagination: 100 rows per page, load more on scroll end; debounce query 300 ms.
- Analytics icon in the header.

### 9.5 `BillAnalyticsSheet`

Separate from the existing `ANALYTICS_SHEET`; it never writes to or reads expense totals.
- Date-range selector (default: all time or current year).
- Summary: total item spend, receipt count, item count.
- Category totals with share bars (built-in/custom category labels + emoji).
- Frequently purchased items (count, total, last purchase).
- Merchant-wise item totals.
- Monthly purchase trend (simple bars/list, BigDecimal aggregated).
- Empty state when no items.

### 9.6 ViewModels

`BillBreakdownViewModel`:
```kotlin
data class BillUiState(
    val parent: Transaction? = null,
    val existingBill: BillWithItems? = null,
    val stage: BillStage = BillStage.IDLE,
    val pendingMode: Boolean = false,
    val draft: BillDraft? = null,
    val scanSource: BillScanSource? = null,
    val stagedImage: File? = null,
    val reconciliation: BillReconciliation? = null,
    val error: String? = null,
    val saving: Boolean = false,
)
```
Functions: `load(transactionUid)`, `loadPending()`, `onImagePicked(uri)`, `retryOcr()`, `enterManual()`, `updateMerchant`, `updateDate`, `updateItem(tempId, ...)`, `addBlankItem()`, `removeItem(tempId)`, `setCategory(tempId, category)`, `attachPending()`, `save(verify: Boolean)`, `discard()`.
It reads the parent via `BillRepository.parent` and never calls a transaction write. `PendingBillDraftStore` is injected here and in `SpendsViewModel`/`EditorViewModel`.

`BillHistoryViewModel`: `filters: StateFlow<BillSearchFilters>`, `items` via `flatMapLatest`, `merchants`, `categories`, `verifiedOnly` (default false), `openParent` event.
`BillAnalyticsViewModel`: `range`, raw rows, aggregated lists; includes both verified and unverified rows with a status badge.

---

## 10. File-by-file change list

### New (production)
| File | Purpose |
|---|---|
| `billbreakdown/data/BillDetail.kt` | Room entity |
| `billbreakdown/data/BillItem.kt` | Room entity |
| `billbreakdown/data/BillEnums.kt` | OCR/verification enums |
| `billbreakdown/data/BillDetailDao.kt` | bill DAO |
| `billbreakdown/data/BillItemDao.kt` | item search/analytics DAO |
| `billbreakdown/data/BillRepository.kt` | persistence + reconciliation orchestration |
| `billbreakdown/data/BillImageStore.kt` | receipt files |
| `billbreakdown/data/PendingBillDraftStore.kt` | in-memory draft for a not-yet-saved expense |
| `billbreakdown/data/BillSearchFilters.kt` | filters + `escapeLike` |
| `billbreakdown/data/BillAnalytics.kt` | pure aggregators |
| `billbreakdown/di/BillModule.kt` | Hilt binding for recognizer |
| `billbreakdown/ocr/BillDraft.kt` | draft models + `BillScanSource` |
| `billbreakdown/ocr/BillImagePreprocessor.kt` | sampled bitmap, EXIF upright, contrast retry |
| `billbreakdown/ocr/BillOcrParser.kt` | pure receipt parser |
| `billbreakdown/ocr/BillReceiptScanner.kt` | OCR + parse + fallback orchestration |
| `billbreakdown/ocr/BillLocalAiParser.kt` | on-device LiteRT fallback |
| `billbreakdown/ocr/BillCloudAiParser.kt` | redacted cloud-AI fallback |
| `billbreakdown/ocr/BillAiJson.kt` | shared AI JSON schema/validation/merge |
| `billbreakdown/ocr/ReceiptTextRecognizer.kt` | interface + ML Kit impl |
| `billbreakdown/ui/BillBreakdownSheet.kt` | attach/review sheet |
| `billbreakdown/ui/BillReviewScreen.kt` | review content |
| `billbreakdown/ui/BillItemRow.kt` | item row |
| `billbreakdown/ui/BillCategoryMenu.kt` | category picker |
| `billbreakdown/ui/BillReconciliationBanner.kt` | match/mismatch card |
| `billbreakdown/ui/ReceiptPreviewDialog.kt` | sampled bitmap preview |
| `billbreakdown/ui/BillItemSearchSheet.kt` | item history/search |
| `billbreakdown/ui/BillAnalyticsSheet.kt` | item analytics |
| `billbreakdown/BillBreakdownViewModel.kt` | review state |
| `billbreakdown/BillHistoryViewModel.kt` | search state |
| `billbreakdown/BillAnalyticsViewModel.kt` | analytics state |
| `billbreakdown/util/BillReconciliation.kt` | pure reconciliation |
| `billbreakdown/util/BillCategorySuggester.kt` | pure category suggestion |
| `res/values/strings_bill.xml` | all new strings (strings.xml is dirty) |
| `res/drawable/ic_receipt.xml` | receipt icon |
| `res/drawable/ic_scan_receipt.xml` | scan icon |
| `res/drawable/ic_bill_items.xml` | item list icon |

### Modified (clean files only)
| File | Change |
|---|---|
| `di/DatabaseModule.kt` | version 24, entities, DAOs, `Migration23to24` |
| `di/AppModule.kt` | provide `BillDetailDao`, `BillItemDao` |
| `di/SpendsRepository.kt` | assign inserted uids; reparent bill in edit/undo |
| `backup/BackupData.kt` | trailing defaulted `billDetails`, `billItems` |
| `di/BackupRepository.kt` | export/restore bill tables in validated order |
| `history/SpentItemActions.kt` | new "Bill breakdown" action |
| `history/DayCard.kt` | pass the action callback |
| `history/History.kt` | open the bill sheet |
| `home/BottomSheets.kt` | register the three sheets |
| `wallet/Wallet.kt` | "Bills & items" entry |
| `editor/Editor.kt` | receipt action for new and saved SPENT transactions |
| `editor/EditorViewModel.kt` | clear the pending bill draft on start/reset |
| `data/SpendsViewModel.kt` | attach the pending bill after `addSpent` assigns a uid |
| `ocr/src/main/java/.../screenshotimport/OcrRecognition.kt` | add structured `OcrDocument` recognition |
| `app/schemas/.../24.json` | generated by KSP, committed |
| `app/src/test/.../di/DatabaseMigrationTest.kt` | loop `23 until 24`, add 23→24 test |
| `app/src/androidTest/.../SpendsRepositoryTest.kt` | constructor update / bill-link case if used |

### New tests
`app/src/test/java/com/danilkinkin/buckwheat/billbreakdown/`
- `BillOcrParserTest.kt`
- `BillAiFallbackTest.kt`
- `BillScanMergeTest.kt`
- `PendingBillAttachTest.kt`
- `BillReconciliationTest.kt`
- `BillCategorySuggesterTest.kt`
- `BillAnalyticsAggregatorTest.kt`
- `BillSearchFiltersTest.kt`
- `BillDaoTest.kt` (Robolectric + in-memory Room)
- `BillRepositoryTest.kt`
- `BillFinancialIsolationTest.kt`
- `BackupBillRoundTripTest.kt`

Do not edit any file in the §3 dirty list.

---

## 11. Implementation phases

### Phase 0 — Baseline and shared helpers
1. Run the existing parser + migration tests before changes (via the job queue, §12).
2. Confirm `normalizeOcrText`, `fixOcrDigitConfusables`, `parseScreenshotAmount`, `findDateInText`, `redactSensitiveText`, `extractJsonContent`, `extractModelContent` are accessible (`internal`/public) from the new package, and that `callAi` + the local AI entry-point pattern can be reused.
3. Do **not** refactor `ScreenshotSpendImport.kt` unless a helper is inaccessible; if it is, change only visibility, never behaviour, and keep its tests green.

Gate: existing tests pass.

### Phase 1 — Data layer
1. Add `BillDetail`, `BillItem`, enums.
2. Add DAOs and Hilt providers.
3. Bump DB to 24, add `Migration23to24`, generate `24.json`.
4. Update `DatabaseMigrationTest` loop and add a 23→24 test.
5. Add `BillRepository`, `BillImageStore`, reconciliation and category-suggester pure functions.
6. Assign inserted uids in `SpendsRepository.addSpent`, add reparent hooks to `editSpent`/`undoRemoveSpent`, update constructor call sites.

Gate: `:app:compileDebugKotlin`; migration test; `BillDaoTest`; `BillRepositoryTest`; `BillReconciliationTest`.

### Phase 2 — OCR, parsing and AI fallback
1. Add structured `OcrDocument` recognition in `:ocr`, `BillImagePreprocessor`, recognizer abstraction + Hilt binding.
2. Implement `BillOcrParser` and `BillReceiptScanner`.
3. Implement `BillAiJson`, `BillLocalAiParser` (reuse `ScreenshotLocalAiEntryPoint` pattern), `BillCloudAiParser` (redact + `callAi`), and merge logic.
4. Add parser/fallback tests with realistic Indian receipt fixtures (₹, GST, qty formats, OCR noise, no items, discount) and fake local/cloud parsers.

Gate: `BillOcrParserTest`, `BillAiFallbackTest`, `BillScanMergeTest` green; no raw OCR text persisted or logged; cloud prompt contains redacted text only.

### Phase 3 — Attach and review UI
1. `PendingBillDraftStore`, `BillBreakdownViewModel` + sheet + review components.
2. Camera/gallery launchers, staged image, processing/error/manual modes, scan-source chip.
3. Item add/edit/delete, category menu, reconciliation banner, receipt preview.
4. Entry points in `SpentItemActions`/`DayCard`/`History` and `Editor`.
5. Pending attach: `EditorViewModel` clears on start/reset; `SpendsViewModel.addSpent` attaches after repository assigns the uid.
6. Save flow and success state.

Gate: compile; `BillRepositoryTest`, `PendingBillAttachTest`; manual review on emulator if available.

### Phase 4 — Item history/search
1. `BillHistoryViewModel` + search sheet.
2. Filters (query, category, date range, merchant, verified-only toggle), pagination, empty/error states.
3. Open parent transaction and receipt preview.
4. Wallet entry point.

Gate: `BillDaoTest` search cases; manual navigation check.

### Phase 5 — Item analytics
1. Pure aggregators + tests.
2. Analytics sheet with date range and charts/lists for both verified and unverified bills (status badge).
3. Header link from search.

Gate: `BillAnalyticsAggregatorTest`; verify it never touches expense totals.

### Phase 6 — Backup, cleanup, regression
1. Extend backup JSON and restore order; round-trip test.
2. Receipt orphan pruning.
3. Run the full 12-scenario matrix (§13).
4. Full unit test suite; update `MASTER.md` log if required by repo rules.

---

## 12. Build and verification commands

Heavy jobs must go through the existing machine-wide queue (AGENTS.md §1):

```powershell
# compile
& D:\buckwheat-testing\job-run.ps1 -Kind compile -Agent opencode

# targeted tests
& D:\buckwheat-testing\job-run.ps1 -Kind test -Tests "*Bill*","*DatabaseMigration*" -Agent opencode

# full unit suite (when the machine is free)
& D:\buckwheat-testing\job-run.ps1 -Kind testfull -Agent opencode

# check
& D:\buckwheat-testing\job-status.ps1
& D:\buckwheat-testing\job-status.ps1 -Id <id>
```

Do not start a second Gradle/emulator job. `GRADLE_USER_HOME` is `D:\buckwheat-testing\gradle-home` (already persisted; set it in the shell if missing).

---

## 13. Test matrix (the 12 requested scenarios)

| # | Scenario | Automated coverage |
|---|---|---|
| 1 | Create an expense without a receipt | Existing expense tests + `BillDaoTest` asserts no bill row |
| 2 | Attach a receipt to an existing expense | `BillRepositoryTest.saveDraft` |
| 3 | Extract multiple items | `BillOcrParserTest` multi-item fixture |
| 4 | Edit an extracted item | `BillRepositoryTest.updateItem` |
| 5 | Add and delete an item | `BillRepositoryTest` |
| 6 | Search for an item | `BillDaoTest.searchByName` |
| 7 | Filter by category and date | `BillDaoTest.searchFilters` |
| 8 | Handle OCR failures | `BillOcrParserTest` empty/garbage + `BillReceiptScanner` fake failure |
| 9 | Mismatched item and parent totals | `BillReconciliationTest` + UI state assertion |
| 10 | Dashboard totals remain unchanged | `BillFinancialIsolationTest` (transaction sums before/after) |
| 11 | Monthly reports remain unchanged | `BillFinancialIsolationTest` (same query path) |
| 12 | Budgets and account balances do not double-count items | `BillFinancialIsolationTest` + `AccountBalances` assertion |

Additional regression tests:
- Migration 23→24 and full 1→24 loop.
- Parent edit reparents the bill; parent delete leaves an orphan that prune removes with its receipt.
- Undo-remove reparents the bill when possible.
- Pending bill draft attaches after `addSpent` assigns a uid, then the store is cleared.
- Pending draft is cleared when the editor starts/resets or the expense is cancelled.
- AI fallback order: rules → local → cloud; each layer skipped when disabled/unavailable.
- AI merge never overwrites a valid rule item and marks appended items `aiAssisted`.
- Cloud prompt uses `redactSensitiveText` and never contains the image path.
- OCR retry picks the better pass and recycles the other bitmap.
- Unique one-bill-per-parent constraint.
- Backup round-trip.
- Receipt file pruning.
- Search LIKE escaping (`%`, `_`, `\`).
- Verified and unverified bills both appear by default; verified-only filter works.
- Analytics aggregation precision with BigDecimal.

Manual QA (emulator, if available): scan/upload a real image, review, edit, save, search, open parent, open receipt, rotate/back.

---

## 14. Acceptance criteria

- [ ] A bill can be attached to an existing SPENT transaction from the history row and the editor.
- [ ] A bill can be staged while creating a new spend and attaches automatically after the expense is saved.
- [ ] Camera and gallery both work with no new permission.
- [ ] OCR failure never blocks manual entry.
- [ ] Weak OCR falls back to on-device AI, then redacted cloud AI, then manual; the review screen shows the source.
- [ ] Every extracted item is editable; add/delete works; category can be changed.
- [ ] Reconciliation shows match/mismatch with the difference and never changes the parent.
- [ ] Saving the bill leaves every existing financial screen and query byte-for-byte unchanged in result.
- [ ] Editing an item never changes `transactions.value`.
- [ ] Editing the parent transaction preserves the bill (or the documented failure case is tested).
- [ ] Deleting the parent leaves no visible bill after prune; receipt orphans are pruned.
- [ ] Item search supports name, category, date range and merchant; parent and receipt are reachable; verified and unverified bills both appear with a badge.
- [ ] Opening a parent from item history opens the editor.
- [ ] Item analytics is separate from the existing analytics and does not feed expense totals.
- [ ] Empty, loading, error and success states exist in every new screen.
- [ ] All strings are in `strings_bill.xml`; no hardcoded UI text.
- [ ] No new permissions or dependencies.
- [ ] Unit tests and migration tests pass; results are reported honestly.

---

## 15. Risks and mitigations

| Risk | Mitigation |
|---|---|
| `Transaction.uid` changes on edit | Logical FK (no destructive cascade); reparent after insert in edit/undo; prune orphans; dedicated test |
| Room schema mismatch in v24 | Generate `24.json` via KSP; `MigrationTestHelper` validates; full 1→24 loop |
| OCR variance / bad receipts | Preprocessing + structured lines + retry, then local AI, redacted cloud AI, then manual review; confidence hints; never auto-save |
| AI fallback privacy | Image never leaves device; only redacted OCR text; respects the AI master toggle; no raw text logged or stored |
| AI fallback latency / failure | Local only when model already downloaded; cloud only when configured; 120s local timeout; every failure still opens manual review |
| Pending draft lost on process death | In-memory store cleared on editor start/reset; no partial bill row is written; documented |
| BigDecimal precision in SQLite | Store TEXT; aggregate in Kotlin, not SQL `SUM` |
| Receipt files leak or orphan | App-private `filesDir`, relative paths, explicit delete + startup prune; exclude from cloud backup if enabled |
| Dirty working tree collisions | Only the §3 clean files are modified; strings in a new file |
| Backup incompatibility | Trailing defaulted JSON fields, same version, validated restore order, round-trip test |
| Search performance | Indexes on `bill_detail_id`, `item_name`, `category`; 100-row pages; debounce |
| Bulk delete/undo loses bills | Undo reparents the bill when possible; otherwise prune with a documented limitation |
| Scope creep into expense splitting | Bill items are informational only; no writes to financial tables |

---

## 16. Definition of done

Implementation phase is done when:
1. All Phase 1–6 gates pass on the machine-wide job queue.
2. `app/schemas/.../24.json` is present and migration tests pass.
3. The 12-scenario matrix is covered by automated tests or explicitly documented manual QA.
4. `git diff --stat -- <changed paths>` and `git diff --cached --stat` show only this feature's files.
5. No dirty/other-owned file was edited.
6. The final report lists modified/new files, DB changes, OCR flow, double-count prevention, test results and remaining limitations.

---

## 17. Effort estimate

| Workstream | Agent sessions | Risk |
|---|---|---|
| Room v24, DAOs, migration, reparent/undo | 1 | Low-medium |
| OCR preprocessing, structured lines, parser | 1-2 | High |
| AI fallback (local + cloud + merge) | 1-2 | High |
| Attach/review UI + pending attach | 2 | Medium |
| Item search/filters | 1 | Low-medium |
| Item analytics | 1 | Low |
| Backup, cleanup, full regression | 1 | Medium |

Total: **8-10 focused sessions**, or one long session with context compression. The bottleneck is OCR variation and Gradle/test time on this laptop, not the data model.
