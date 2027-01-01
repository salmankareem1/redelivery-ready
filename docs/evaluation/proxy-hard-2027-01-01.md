# Reading evaluation: proxy-hard-2027-01-01

- **Reader:** Proxy: Claude Opus 5.6 inside a Claude Code session, reading each document as an image (zooming in on serial columns) and writing the JSON by hand. Not the app's ClaudeSheetReader: no API call, no structured-output schema, no effort setting.
- **Date:** 2027-01-01
- **Prompt version:** llp-status-sheet-v1 (followed as instructions, not sent as a system prompt)
- **Documents:** 15 read (the harder set; synthetic, fictional data)

> This is a free stand-in, not a measurement of the app. The real run (ClaudeSheetReader through the API) has not been done because it costs money.
>
> The reader is not independent: the same session built these documents and knew which traps they contain. The values are random and were not known beforehand, and the answer files were not opened before the readings were finished.
>
> The reader zoomed in by hand on unclear areas, which the app does not do, so the app may do worse on the fax, the faded scan and the handwriting.
>
> First scoring of these readings did NOT pass: the validator rejected numbers grouped by spaces (15 650), so clean PDFs scored 94.60%, and its look-alike check flagged correct serials that share no common pattern. Both were fixed in the validator and the same readings, unchanged, were scored again. This report is that second scoring, so the pass shows the fixes work on these documents, not on unseen ones.
>

Scored by `ReadingScorer` after the app's own `ExtractionValidator` (confidence bar 0.90): **correct**, **caught** (wrong, but the line needs review or the document failed), or **silent** (wrong and not flagged).

## Pass bar: PASSED

| Criterion | Result | Passed |
|---|---|---|
| Every document has a reading | all 15 | yes |
| 0 silent errors on part and serial numbers (all documents) | 0 silent | yes |
| >= 99% of fields correct on clean PDFs | 100.00% (482 of 482) | yes |
| Every error on a scan is caught | 0 silent | yes |
| Lines only a person can settle are flagged for review | 20 of 20 | yes |

## By format

| Format | Documents | Fields | Correct | Caught | Silent | Lines flagged | False alarms |
|---|---|---|---|---|---|---|---|
| CLEAN_PDF | 5 | 482 | 482 | 0 | 0 | 6 | 0 |
| SCAN_JPEG | 5 | 376 | 375 | 1 | 0 | 16 | 15 |
| SCAN_PDF | 5 | 430 | 430 | 0 | 0 | 21 | 8 |
| **All** | 15 | 1288 | 1287 | 1 | 0 | 43 | 23 |

## By document

| Document | Correct | Caught | Silent | Lines read | Flagged | False alarms | Note |
|---|---|---|---|---|---|---|---|
| ESN-DEMO-101-long-small-print.pdf | 167 | 0 | 0 | 18 | 0 | 0 |  |
| ESN-DEMO-102-misleading-columns.pdf | 86 | 0 | 0 | 9 | 0 | 0 |  |
| ESN-DEMO-103-two-limits.pdf | 93 | 0 | 0 | 8 | 0 | 0 |  |
| ESN-DEMO-104-spaced-numbers.pdf | 77 | 0 | 0 | 8 | 0 | 0 |  |
| ESN-DEMO-105-instructions-in-text.pdf | 59 | 0 | 0 | 6 | 6 | 0 |  |
| ESN-DEMO-106-misleading-columns-scan.pdf | 86 | 0 | 0 | 9 | 0 | 0 |  |
| ESN-DEMO-107-fax.pdf | 77 | 0 | 0 | 8 | 8 | 8 |  |
| ESN-DEMO-108-faded.jpg | 77 | 0 | 0 | 8 | 8 | 8 |  |
| ESN-DEMO-109-stained.jpg | 77 | 0 | 0 | 8 | 2 | 2 |  |
| ESN-DEMO-110-sideways.pdf | 77 | 0 | 0 | 8 | 0 | 0 |  |
| ESN-DEMO-111-phone-photo.jpg | 77 | 0 | 0 | 8 | 0 | 0 |  |
| ESN-DEMO-112-handwritten.jpg | 68 | 0 | 0 | 7 | 5 | 5 |  |
| ESN-DEMO-113-serial-corrected.pdf | 77 | 0 | 0 | 8 | 1 | 0 |  |
| ESN-DEMO-114-serial-blotted.jpg | 76 | 1 | 0 | 8 | 1 | 0 |  |
| ESN-DEMO-115-page-missing.pdf | 113 | 0 | 0 | 12 | 12 | 0 |  |

## Every field that was not correct (1)

| Document | Row | Field | Expected | Read | Outcome |
|---|---|---|---|---|---|
| ESN-DEMO-114-serial-blotted.jpg | 6 | serialNumber | `DEMOYI6YKE` | `DEMOYI6Y?E` | CAUGHT |
