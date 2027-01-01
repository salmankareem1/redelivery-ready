# Redelivery Ready: project brief for Claude

Read this at the start of every session.

## What we're building

An open-source tool that helps an aircraft lessor prepare for lease returns:

1. **Read**: AI turns messy LLP records (PDFs, scans, spreadsheets) into structured part data.
2. **Check**: a Java rules engine compares the current LLP status against the last status accepted by the lessor and flags discrepancies.
3. **Decide**: analytics scores each aircraft's redelivery risk, estimates the cost of delay, and ranks which reviews to do first.

Scope is locked: **Airbus A320 family, life-limited parts only** (engines, landing gear, APU). Anything outside that goes in `docs/later.md`, not into the code.

## Hard rules

- **Synthetic data only.** Never use real lessor, lessee, airline, aircraft serial numbers or maintenance records. Fictional names must be obviously fictional.
- **Nothing from Salman's previous employers.** No code, data, screenshots or documents from IBS Software or its clients. Build only from public sources (IATA guidance, published papers) and our own synthetic data.
- **AI proposes, code decides.** AI output is never trusted directly. Every value the AI extracts is validated by Java code before it is stored or used, and anything uncertain is flagged for human review, not guessed.
- **No secrets in the repo.** API keys go in environment variables, never in code or committed files.

## How to work with Salman

- Work in **small steps**. One step = one clear change that can be run and checked.
- Before writing code, say in 2-3 lines what you're about to do and why. Wait for a go-ahead on anything that changes the architecture, adds a dependency, or changes the database schema.
- After each step: run the tests, show the result, and suggest a commit message.
- Explain domain terms in plain English the first time they appear.
- If a step fails, show the error and the fix. Never hide a failing test.

## Tech and conventions

- **Backend:** Java 21, Spring Boot 3.5, Maven. Package root `io.github.salmankareem1.redelivery`, one package per feature (`aircraft`, `parts`, `documents`, `rules`, `findings`, `analytics`).
- **Database:** PostgreSQL with Flyway. Every schema change is a new migration file `V<n>__<description>.sql`; never edit an applied migration.
- **AI:** the official Anthropic Java SDK (`com.anthropic:anthropic-java`), chosen over Spring AI on 2026-12-30 for direct PDF/image input, strict structured output and refusal fallbacks. Model `claude-opus-5-5`. Credentials from `ant auth login` or the `ANTHROPIC_API_KEY` environment variable, never in the repo. Prompts live in `backend/src/main/resources/prompts/`.
- **Frontend:** React + TypeScript + Vite, in `frontend/`. Charts with Recharts.
- **Tests:** JUnit 5 + Mockito for Java; every rule in the rules engine has its own unit tests, including a case where it should NOT fire.
- **Commits:** short imperative messages, e.g. `Add LLP status entity and migration`.

## Domain glossary (expand in docs/glossary.md)

- **Lessor / lessee:** the owner of the aircraft / the airline leasing it.
- **Redelivery:** returning the aircraft to the lessor at the end of the lease.
- **PRR:** pre-redelivery records review, done months before redelivery.
- **LLP:** life-limited part, which must be retired after a set number of cycles (e.g. engine disks, landing gear).
- **Cycles / CSN / TSN:** one take-off and landing = one cycle; CSN = cycles since new; TSN = time (hours) since new.
- **BTB:** back-to-birth traceability, the unbroken history of a part from manufacture.
- **LLP status sheet:** a table listing each LLP's part number, serial number, CSN, life limit and remaining cycles.
- **MSN:** manufacturer serial number of the aircraft.

## Background reading

- Flanagan et al. (2026), *From turbulence to efficiency: Optimizing the Airbus A320 pre-redelivery records using DMAIC and lean principles*, Journal of Air Transport Management. https://doi.org/10.1016/j.jairtraman.2026.103030
- IATA guidance on LLP traceability and aircraft leases.

## Current status

Day 3 (2026-12-10):

- **Done:**
  - Skeleton: Spring Boot + PostgreSQL + React, `/api/aircraft` endpoint.
  - Glossary and open questions in `docs/`; research notes with sources in `docs/data-model-research.md`.
  - `V2__llp_model.sql`: asset, document, llp_status_sheet, llp_record, llp_limit, finding, plus fictional seed data (3 aircraft, 6 engines, 3 planted discrepancies D1-D3).
  - JPA entities and repositories; repository tests on Testcontainers.
  - `parts.RemainingLifeCalculator`.
  - `rules` package: `RulesEngine` with six rules (serial changed, remaining mismatch, cycles gain mismatch, cycles decreased, part missing, life limit reached). The seed data gives exactly the three planted findings.
  - Findings API: run the rules per aircraft, list findings, confirm or dismiss (row-locked, decisions final, dismiss needs a note). No sign-in yet: the reviewer name is typed in.
  - Rule severities updated from Q17/Q20 answers: serial changed CRITICAL (documents can't be linked yet); cycle gain CRITICAL if the part gained more, WARNING if fewer; remaining-life message mentions thrust-rating pro-rating.
  - Frontend findings page (hash routing `#/aircraft/{msn}`, no router library). Frontend tests: Vitest + React Testing Library + jsdom, `npm test`.
  - Read stage design approved (2026-12-30): Anthropic Java SDK instead of Spring AI; PDFBox (test scope) for synthetic documents; migration V3 adds an `extraction` table and a sheet review status; an extracted sheet needs a person's acceptance before the rules use it; pass bar = 0 silent errors on part/serial numbers, >=99% field accuracy on clean PDFs, every scan error caught (NEEDS_REVIEW).
  - Read step 1 done: `documents.synthetic` (test code) generates 52 documents from the seed data with answer files, into `backend/target/synthetic-documents/`. Traps: scans, page break after row 3 (ESN-DEMO-002 CURRENT), hand correction on row 2 (ESN-DEMO-003 CURRENT, expects review). Seed serials mix O and 0 ("DEMO-001"), which scans test naturally.
  - Read step 2 done: migration `V3__document_reading.sql` (document.sheet_kind + size_bytes; llp_status_sheet.review_status AWAITING_REVIEW/ACCEPTED/REJECTED with reviewer fields and extraction_id; new `extraction` table with raw_output JSONB, model, effort, prompt_version, tokens, status). `ComparisonLoader` uses only ACCEPTED sheets. Upload API (`POST /api/assets/{id}/documents`), `GET /api/aircraft/{msn}/assets`, `DocumentStorage` (SHA-256 file names under `DOCUMENT_STORAGE_DIR`, default `backend/data/documents`, git-ignored; type detected from magic bytes; 20 MB limit; duplicates 409).
  - Read step 3 done: `documents.reading` package. `ClaudeSheetReader` (beta messages endpoint: PDF document / image block, structured output to `ExtractedSheet` with effort, server-side refusal fallbacks `fallbacksDefault()`; client created lazily). Prompt `prompts/llp-status-sheet-v1.md`. `ExtractionValidator` decides (engine serial match, date, numbers, units, column sizes, confidence >= 0.90, reader notes, duplicates). `DocumentReadingService`: `POST /api/documents/{id}/read` (202, background, one at a time), no DB transaction during the AI call, READING documents marked FAILED on restart. Reading is off unless `REDELIVERY_AI_ENABLED=true`. Tests use hand-made fixture answers (`FakeSheetReader`), never the API. anthropic-java 3.27.0 (its 58 MB core jar had to be fetched with curl and checked against Central's SHA-1 because of the TLS errors).
  - `V4__extraction_raw_output_text.sql` (approved 2026-12-30): `extraction.raw_output` is now TEXT, so the AI's answer is kept byte for byte, even when it isn't valid JSON (the extraction is SUCCEEDED, the document FAILED).
  - Evaluation harness (replay only, never calls the API): `documents.evaluation` test code. `ReadingScorer` scores each field CORRECT / CAUGHT / SILENT after `ExtractionValidator`; `EvaluationReport` checks the pass bar; `ReadingEvaluationTest` is tagged `evaluation`, runs with `mvn test -Pevaluation`, reads `src/test/resources/recorded/<run>/` and writes `docs/evaluation/<run>.md`.
  - Proxy run `proxy-2026-12-30`: Claude in this Claude Code session read the 52 documents by hand. NOT a measurement of the app and not independent (the same session built the documents). It passed with 2600/2600 fields correct and 0 silent errors; all 3 corrections were flagged, plus 1 cautious false alarm (a speckled digit on the ESN-DEMO-002 scan).
  - Known gap: the model that actually answered after a refusal fallback isn't recorded.
  - Validator safety net (2026-12-30): independent checks so a confident misread can't pass on the AI's confidence alone. Within the sheet: limit - used = remaining (calendar ±1), whole cycles/landings/days, look-alike character pattern among similar serials/part numbers. Against the latest earlier ACCEPTED sheet (`PriorSheet`, built in `DocumentReadingService`): look-alike serial/part numbers, serial belonging to another part (row mix-up, both rows flagged), unread parts, cycles down, part gain != engine gain (Q17: exact), engine CSN no part agrees with. Flags only (NEEDS_REVIEW), never corrections; D2 and D3 lines are now flagged at reading too (the sheet's own errors). `MisreadInjectionTest` (normal build = regression guard; `-Pevaluation` writes `docs/evaluation/misread-injection.md`): with an accepted sheet 735/739 planted misreads caught, without 1110/1514; the old validator caught 0. The scorer's false alarm = flagged where a perfect reading isn't.
  - Compliance check (2026-12-30): `V5__fictional_msns.sql` renames the sample MSNs 9001-9003 to DEMO-9001..DEMO-9003 (numeric MSNs could be real airframes); a test asserts no seeded MSN is numeric. Q20 no longer cites the ASA LLP manual/bulletin (possibly IATA-derived). The GitHub repo is **public on purpose** (MIT): Salman uses it to show the work and connect with people, so treat every commit as public.
  - Read step 5 done (2027-01-01): `documents.review` package (`GET /api/documents/{id}/sheet`, `POST /api/sheets/{id}/accept|reject`, row-locked, final; accept needs every non-VALID line in `checkedLineIds`; reject needs a note) and `GET /api/documents/{id}/file`. A REJECTED document can be read again; the rejected sheet is kept. Values are never editable. Frontend: `StatusSheets` (upload, read, status) on the aircraft page, `SheetReviewPage` at `#/aircraft/{msn}/documents/{id}`.
  - Free demo: `mvn spring-boot:test-run` (`demo` test package) runs the real app on a throwaway database with the saved proxy readings; one document is misread on purpose at first. Use it for browser checks instead of the API.
  - Harder synthetic set (2027-01-01): `HardDocuments` (test code, 15 documents, engines ESN-DEMO-101..115, seeded random values, own accepted-sheet history for some) written to `backend/target/synthetic-documents-hard/`. Proxy run `proxy-hard-2027-01-01` (`"documentSet": "hard"` in `run.json`), same caveats as the first. It failed at first and led to: `ExtractionValidator` accepts space-grouped thousands; the odd-character check only runs when the other values share a letter/digit pattern; a `?` in a part/serial number is flagged; prompt `llp-status-sheet-v2` (decoy columns, module headings, page = position in the file, missing pages, `?` for unreadable, ISO dates). v2 has never been sent to the API.
  - Known gap: a missing page is only noticed if the reader reports it or an accepted sheet lists the missing parts.
  - README screenshots in `docs/screenshots/` (2027-01-01), taken from the free demo with headless Edge (`msedge --headless=new --screenshot`). Retake them when those pages change.
  - Decide step 1 done (2027-01-01): `analytics` package, `GET /api/portfolio/risk`, shown on the portfolio page. Weights approved by Salman, in `application.yml` under `redelivery.risk` (`RiskPolicy` refuses misleading settings). `RulesEngine.check` re-evaluates the latest accepted sheets without saving: only findings whose fingerprint still applies count, and anything unassessed is listed as a gap. Nothing is stored.
  - Decide step 2 done (2027-01-01): `ReviewQueueService`, `GET /api/portfolio/reviews`, `ReviewFirst.tsx` on the portfolio page. Open findings that still apply plus AWAITING_REVIEW sheets; a sheet counts as 20 points (`sheet-waiting`, ordering only) and wins ties.
  - Decide step 3 done (2027-01-01): `DelayCost` + `POST /api/delay-cost` (stateless), `DelayCostForm.tsx` on the aircraft page. Only the user's own figures, no defaults (question 11 in `docs/questions.md` is unanswered). Saving them would need a migration.
  - Demo gotcha: each start rewrites `target/demo-documents` with new bytes, so wait for the "DEMO:" line in its log and never upload a copy from an earlier start (the reading fails).
- **Local setup:** the Docker database is on host port **5433** (a native PostgreSQL holds 5432). `mvn test` needs Docker running.
- **Open:** IATA-dependent questions in `docs/questions.md` are for Salman to answer by reading the guidance directly, outside any AI tool; never read IATA documents with AI.
- **Deferred from Q17/Q20:** remaining-life-vs-cycles check (needs a reason field), ±1–2 cycle cut-off tolerance (needs sheet times), replacement-part cycle reconciliation (needs install events), HIGH/MEDIUM severities (needs a migration; HIGH maps to WARNING for now).
- **No paid usage:** Salman can't pay for anything now. No real API calls, credits or paid tools; the real step 4 run (app's `ClaudeSheetReader`, ~$5-8) waits until it can be funded, and needs Salman's go-ahead first.
- **Next (not agreed yet):** more rules; a write-up of the project (roadmap week 4).
- **Slow or timing-out tests:** check free memory first (8 GB machine). Stop the demo before running the full suites; frontend tests hit their 5 s timeout when memory runs out.
- **npm:** large downloads sometimes fail on this machine with `ERR_SSL_DECRYPTION_FAILED_OR_BAD_RECORD_MAC`; installing one package at a time with `--maxsockets=1` worked.
