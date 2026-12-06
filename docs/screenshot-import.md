# Screenshot spend import

Import spend records from receipt, payment-app, or bank-statement screenshots. Text recognition is on-device, extraction is local-first, and AI is only a redacted fallback. Every record is reviewed one by one before commit.

## Flow

1. **Entry:** Settings → *Import from screenshot* (`SCREENSHOT_IMPORT_SHEET`, `ScreenshotImportSheet`).
2. **Input:** Pick image (`ActivityResultContracts.GetContent`) or capture photo (`TakePicturePreview`).
3. **OCR:** On-device ML Kit Text Recognition (`com.google.mlkit:text-recognition`, `recognizeTextFromUri` / `recognizeTextFromBitmap` in `screenshotimport/ScreenshotSpendImport.kt`). The image is never uploaded for OCR.
4. **Local extraction first:** `parseScreenshotDraftsLocally` parses the normalized OCR text without network access. It understands:
   - receipt line items, amount columns, currency symbols/words, thousands separators, and decimal commas;
   - totals/grand totals when no item lines exist;
   - payment screenshots such as “You paid” + amount + “to Merchant”;
   - dated statement rows, ISO and common `dd/mm/yyyy`, `dd Mon yyyy`, and month-name dates;
   - bank statement `Dr`/`Cr` direction markers (debits kept, credits skipped);
   - amount-only lines that belong to the previous item label;
   - ignores totals when item lines exist, and skips tax, discount, change, credit, refund, income, order/card/account/phone/email noise.
5. **AI fallback only if local extraction finds nothing:** `redactSensitiveText` removes card, account, phone, email/UPI, URL, and reference/order IDs before `callAi(context, systemPrompt, userPrompt)` from `ai/AiBackend.kt` uses the same provider URL/key/model and AI master toggle as voice. Responses are parsed with `keyboard/VoiceAi.parseVoiceAiContents` (the voice JSON contract: `{amount, comment, date}`).
6. **Offline last resort:** If AI is `NotConfigured`, fails, or returns no usable amount, the existing `keyboard/VoiceInputParser.parseVoiceInputs(text)` is used. Drafts are validated with `util/numberExtensions.parseAmountToBigDecimal` and non-positive amounts are rejected.
7. **Review (1-by-1, no auto-commit):** User can edit amount/comment/date, **Skip**, **Delete**, **Add manually**, navigate **Next**, and explicitly **Add this record**. Each committed record is added individually via `SpendsViewModel.addSpent(Transaction(type=SPENT,...))`. Nothing is bulk-imported on parse.

## Privacy notes

- OCR text stays on-device.
- AI is not called when local parsing already found records.
- Before any AI call, card numbers, account numbers, phone numbers, emails/UPIs, URLs, and reference/order IDs are replaced with `[card]`, `[account]`, `[phone]`, `[email]`, `[upi]`, `[url]`, `[id]`, or `[number]`.
- The AI prompt explicitly states that the text is redacted and forbids inventing values.
- The review screen labels whether records were parsed locally or with redacted AI text.

## Notes

- Amounts are normalized with `parseScreenshotAmount` / `parseAmountToBigDecimal`; committed amounts must be positive.
- Dates accept AI/relative formats through `parseVoiceAiDate` and are editable in review.
- Existing voice, CSV import/export, backup, and other flows are unchanged.

## Key files

- `app/src/main/java/.../screenshotimport/ScreenshotSpendImport.kt` — OCR, local parser, redaction, prompts, AI fallback, draft mapping.
- `app/src/main/java/.../screenshotimport/ScreenshotImportSheet.kt` — pick/capture, progress/errors, privacy/source note, review UI.
- `app/src/main/java/.../home/BottomSheets.kt` — sheet registration.
- `app/src/main/java/.../settings/Settings.kt` — entry point.
- `app/src/main/res/values/strings.xml` — UI strings.
- `gradle/libs.versions.toml`, `app/build.gradle.kts` — ML Kit dependency.
- Tests: `app/src/test/java/.../screenshotimport/ScreenshotSpendImportTest.kt` (local parsing, amount normalization, redaction, prompts) plus existing `keyboard`/`ai` parser tests. Run `./gradlew.bat :app:assembleDebug` and `./gradlew.bat testDebugUnitTest`.
