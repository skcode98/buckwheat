# Bank statement import fix plan (tracked)

User report (2026-12-07): imported values are wrong, many duplicates, multi-month/full-year files mishandled; statement formats differ every time (sometimes +/- signs); wants only spends (skip incoming/credits), a way to check/skip individual rows (e.g. person-to-person sends), and an Advanced column-mapping option. CSV/PDF columns should auto-match our fields when the header format matches.

## Root causes found in code

- Trailing `Dr`/`Cr` in an amount cell ("1,250.00 Dr") is stripped by the amount parser but the direction is discarded → unsigned positive amounts all become INCOME.
- `importTransactions` dedupe: exact-key `LinkedHashMap` drops legitimate identical repeats inside one statement (two ₹250 coffee spends), and the day-level key drops same-amount/same-merchant repeats on the same day — imported totals come out lower than the statement. Re-import protection needs multiset (count-based) semantics.
- Header matching is exact-set based: "Amount (INR)", "Debit Amount (Rs)" normalize to `amountinr`/`debitamountinr` and never match → whole import empty or wrong column.
- Header row = first row containing ANY known word; preamble lines can win over the real header.
- Missing date patterns: `dd-MMM-yyyy`, `dd-MMM-yy` (very common in bank exports) fail → rows skipped.
- XLSX reader reads only the first worksheet — multi-sheet (month-per-sheet) workbooks lose months.
- No spends-only filter, no per-row exclusion in preview, no manual column mapping. PDF direction defaults to SPENT for unsigned amounts (credits misread unless Cr/income words present) — preview is the safety net.

## Slices

- [x] B1 Parser correctness: trailing Dr/Cr (and trailing minus) direction preserved; type markers trimmed (`dr.`); new date patterns `dd-MMM-yyyy/yy`, `dd-MM-yy`; amount+type routing unit tests (+ month-name case normalization: "DEC" failed, "Dec" passed)
- [x] B2 Header detection v2: best-scoring header row (date + amount/debit/credit required), contains-based matching (debit/credit/withdraw/deposit/amount/date/description substrings, debit/credit checked before amount), tolerant to `(INR)`/`(Rs.)` suffixes; tests with HDFC/SBI/ICICI-style headers
- [x] B3 Column mapping model: pure `ColumnMapping` + `detectColumns` + `parseTable(table, mapping)`; manual mapping overrides auto-detect (indexes may be -1 = none); unit tests
- [x] B4 XLSX multi-sheet: read all worksheets and concatenate (repeated headers tolerated by parser)
- [x] B5 Dedupe multiset: count-based dedupe for statement imports (new `statementMode` param on `importTransactions`): skip only as many copies as already exist in DB (active + archived), keep legitimate within-file repeats; other callers unchanged
- [x] B6 Preview upgrades: grouped count summary (spends/income totals + month range), "Import spends only" toggle (skips INCOME rows), per-row include checkbox (exclude person transfers etc.), excluded rows never written; confirm reports actual imported count
- [x] B7 Advanced mapping UI: in the preview sheet, an "Advanced: column mapping" expandable with a dropdown per field (Date*, Description, Amount, Debit, Credit, Type, None) defaulting to auto-detect; changing a mapping re-parses instantly from the retained raw table (CSV/XLSX only; PDF shows a note instead)
- [x] B8 Emulator verification: import multi-month CSV (debit/credit, signed, trailing-Dr variants), multi-sheet XLSX, spends-only on, row untick, mapping override (wrong headers), re-import same file (no duplicates), check DB + History per month
  - Verified on emulator (2026-12-07): multi-month CSV with preamble + "(INR)" headers auto-detected (7 rows, 0 skipped); summary showed 6 spends/1 income; spends-only toggle excluded the salary credit; unticking "UPI TO RAMESH PERSON" excluded it; both identical ₹1500 groceries rows imported (multiset dedupe); November/December dates landed correctly in transactions. Re-import added only the previously excluded Ramesh row — no duplicates. Weird-headers file opened the sheet with 0 rows; Advanced mapping (day/what did i do/how much) re-parsed to 2 rows live. Dropdown anchor fix: disabled TextField so taps reach the menu (enabled read-only field consumed taps for focus).

## Final

- [x] Targeted + full unit tests green locally (statementimport suite; full suite via CI)
- [x] Commit per slice, push, CI Build+Tests green on final HEAD (`26cf10dc`)
