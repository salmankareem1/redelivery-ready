# Redelivery Ready

An open-source learning project: a tool that reads aircraft life-limited part (LLP) records, checks them against rules, and helps a lessor see which lease returns are at risk and what that could cost.

> **Status:** In active development. Data model, remaining-life calculator, rules engine (Check stage), findings API and findings page are in place. Document reading (Read stage): upload, AI extraction with Java validation, and the screen where a person accepts or rejects each reading are built and tested with fake and saved AI answers; it has not yet been run against the real API or measured. Decide stage: priority score, review-first list and a cost-of-delay calculator.
> **Data:** everything in this repository is synthetic. No real lessor, lessee, aircraft or maintenance records are used.

## What it looks like

**A person checks what the AI read.** The original scan is on the left and the values read from it are on the right. Here the remaining cycles on row 2 were corrected by hand, so the line is flagged and the sheet can't be accepted until someone ticks that they checked it.

![Review page: a scanned status sheet next to the values read from it, with row 2 highlighted because of a hand-written correction](docs/screenshots/review-sheet.png)

**The rules compare the sheet with the last one the lessor accepted.** Here a turbine disk has a different serial number, and the finding lists the documents needed to support the change.

![Findings page for aircraft DEMO-9001: a critical "Serial number changed" finding comparing the last accepted sheet with the current one](docs/screenshots/findings.png)

**The portfolio page shows which aircraft to look at first, and why.** Below that, one list across all aircraft shows the decisions waiting for a person, most urgent first.

![Portfolio page: three aircraft ranked High, Medium and Low, each with the findings and days to return behind its score, above a list of four decisions to make](docs/screenshots/portfolio.png)

All three are from the [free demo](#free-demo-of-the-ai-reading-and-review), which replays saved readings of fictional documents instead of calling the AI.

## The problem

When a leased aircraft goes back to its owner, the lessor reviews its technical records first. Records for life-limited parts (engines, landing gear, APU) are a frequent source of delay and dispute. Comparing a lessee's current LLP status sheet against the last status the lessor accepted is slow, manual work.

Background reading:
- Flanagan, Nash, Kourousis & Hunt (2026), *From turbulence to efficiency: Optimizing the Airbus A320 pre-redelivery records using DMAIC and lean principles*, Journal of Air Transport Management, 135, 103030. https://doi.org/10.1016/j.jairtraman.2026.103030
- IATA, *Guidance Material and Best Practices for Life-Limited Parts (LLPs) Traceability*.

## How it will work

1. **Read** — AI turns messy PDFs, scans and spreadsheets into structured part data.
2. **Check** — a Java rules engine compares that data with the last accepted status and flags discrepancies (swapped parts, cycle inconsistencies, missing certificates).
3. **Decide** — analytics scores each aircraft's redelivery risk, estimates the cost of delay, and suggests which reviews to do first.

**Scope:** Airbus A320 family, life-limited parts only.

## Tech stack

Java 21 · Spring Boot · PostgreSQL · Flyway · React · TypeScript · Vite · Docker

## Running locally

Requirements: Java 21, Maven, Node 20+, Docker.

```bash
# 1. Database (PostgreSQL on localhost:5433)
docker compose up -d db

# 2. Backend (http://localhost:8080)
cd backend
mvn spring-boot:run

# 3. Frontend (http://localhost:5173)
cd ../frontend
npm install
npm run dev
```

Or run the database and backend together with `docker compose up --build`.

**Port 5433:** the database container is published on host port **5433**, not the usual 5432, so it doesn't clash with a PostgreSQL installed directly on your machine. The backend connects to `jdbc:postgresql://localhost:5433/redelivery` by default; override it with the `DB_URL` environment variable. Inside Docker Compose the backend still uses `db:5432`.

### Free demo of the AI reading and review

```bash
cd backend
mvn spring-boot:test-run
```

Runs the real application with a throwaway database and **saved readings** of the synthetic documents: no API key, no API calls, no cost. Start the frontend as above, open DEMO-9001 and upload files from `backend/target/demo-documents/`. `ESN-DEMO-001-CURRENT-table-scan.pdf` is misread on purpose the first time (a letter O for a zero), so you can see the checks catch it. Needs Docker and a free port 8080.

### Tests

```bash
cd backend
mvn test
```

Docker must be running: repository and rules-engine tests start a throwaway PostgreSQL with Testcontainers, apply the Flyway migrations and use the synthetic seed data.

```bash
cd frontend
npm test
```

Frontend tests use Vitest and React Testing Library with a fake API, so no backend is needed.

### Synthetic test documents

`mvn test` also generates the synthetic LLP status-sheet documents the AI extraction will be measured against, into `backend/target/synthetic-documents/` (52 documents, each with a `<file>.expected.json` answer file). They are built from the seed data in two layouts of this project's own design: clean PDFs, degraded image-only scans (PDF and JPEG), a table split across two pages, and a hand-written correction. Every page is marked as a fictional test document. To write them elsewhere: `mvn test -Dtest=SyntheticDocumentsTest -Dsynthetic.out=<folder>`.

A **harder set** of 15 documents goes to `backend/target/synthetic-documents-hard/`: 18 parts in small print, misleading extra columns, cycle and calendar limits together, `15 650` style numbers, text addressed to AI readers, a fax, a faded copy, stains and a stamp, a sideways scan, a phone photo, handwriting, a hand-corrected serial, a blotted serial and a missing page. The values are random (the same on every run), and the serials are full of look-alikes such as O/0 and I/1.

### Reading evaluation

`mvn test -Pevaluation` scores saved AI readings of the 52 synthetic documents against their answer files, after the app's own validator, and writes a report to `docs/evaluation/<run>.md`. Each field is **correct**, **caught** (wrong, but flagged for review) or **silent** (wrong and not flagged). It never calls the API: it replays answers saved under `backend/src/test/resources/recorded/<run>/` (choose with `-Devaluation.run=<run>`). Normal `mvn test` skips it.

The first run, [`proxy-2026-12-30`](docs/evaluation/proxy-2026-12-30.md), is a **free stand-in, not a measurement of the app**. Claude read each document in a Claude Code session and wrote the answers by hand, without the app's API call, schema or effort setting. That session also built the documents, so it wasn't an independent reader. Result: 2600 of 2600 fields correct, 0 silent errors, all 3 hand corrections flagged, and 1 cautious flag on a value that was actually right. The real measurement (the app's `ClaudeSheetReader` through the API) is postponed because it costs money.

The second run, [`proxy-hard-2027-01-01`](docs/evaluation/proxy-hard-2027-01-01.md), does the same with the 15 harder documents, again as a **free stand-in, not a measurement of the app**. The first scoring **failed**: the validator couldn't read numbers grouped by spaces, and it flagged correct serials by mistake. After fixing both, the same readings gave 1287 of 1288 fields correct and 0 silent errors; the one wrong field is the blotted serial, which was flagged. All 20 lines only a person can settle were flagged, plus 23 lines that were right but hard to read (fax, faded, stamped and handwritten pages).

### The safety net under the AI

The AI's own confidence can't reveal a *confident* misread, so the validator runs independent checks before anything is stored. A failed check never changes a value: it marks the line for a person to check against the document.

- **Within the sheet:**
  - the figures must add up (limit − used = remaining);
  - cycles, landings and days must be whole numbers;
  - a look-alike character where every similar serial or part number on the sheet has the other kind (O among 0s, 5 among Ss); skipped when the values share no common pattern;
  - a `?`, which the reader puts in place of a character it can't read.
- **Against the engine's last accepted sheet:**
  - serial or part numbers that differ only by look-alikes (O/0, I/1, S/5, B/8);
  - a serial that belongs to another part (rows read out of line);
  - parts that weren't read;
  - cycles that went down;
  - a part whose cycle gain differs from the engine's;
  - an engine CSN that no part's gain agrees with.

[`misread-injection.md`](docs/evaluation/misread-injection.md) measures this for free: it plants realistic misreads into correct readings, one at a time and always at confidence 0.98, and counts what gets through. With an accepted sheet to compare with, **735 of 739** are caught; the 4 left are on a newly fitted part with no earlier figures. Without one (an engine's first sheet), 1110 of 1514 are caught; the report lists what can't be caught without a reference. The validator before these checks caught **0** of them. These misreads are planted by code, so this measures the safety net, not the reader.

## What works so far

- **Data model** (Flyway `V2__llp_model.sql`): aircraft, assets (engines, landing gear, APU), documents, LLP status sheets, LLP lines, life limits (cycles, hours, landings or calendar days; several per part) and findings. Seed data: 3 fictional aircraft, 6 fictional engines, a last accepted and a current sheet per engine, with 3 planted discrepancies.
- **Remaining-life calculator:** remaining life per limit, the limiting limit, and whether the sheet's own "remaining" figure adds up.
- **Rules engine:** compares each engine's current sheet with its last accepted sheet and saves findings for a human to review. Re-running never duplicates a finding.

| Rule | Severity |
|---|---|
| Serial number changed for the same part number | CRITICAL: the removal record, installation record with release to service, release certificate and proven cycle history can't be shown yet (no document linking) |
| Stated remaining life doesn't add up | CRITICAL if overstated, WARNING if understated. The message notes the figure may be pro-rated for thrust rating |
| Part gained a different number of raw cycles than its engine (zero tolerance) | CRITICAL if it gained more, WARNING if fewer (fewer can be legitimate) |
| Cycles went down (engine CSN or a part's cycles used) | CRITICAL |
| Part on the last accepted sheet is missing from the current sheet | WARNING |
| Life limit reached | CRITICAL |

Severities for the serial and cycle rules follow `docs/questions.md` Q17 and Q20, answered from non-IATA public sources and pending the owner's own check against the IATA guidance.

- **Findings API:**

| Endpoint | What it does |
|---|---|
| `GET /api/portfolio/risk` | Every aircraft with its priority score, the reasons for it and what could not be assessed, most urgent first. |
| `GET /api/portfolio/reviews` | Everything waiting for a person: sheets to review and open findings, most urgent first. |
| `POST /api/delay-cost` | Works out the cost of a late return from the figures sent. Nothing is stored. |
| `POST /api/aircraft/{msn}/rules/run` | Runs the rules on every engine fitted to the aircraft. Safe to repeat: known findings are not saved again. |
| `GET /api/aircraft/{msn}/findings?status=OPEN` | The aircraft's findings, most severe first. `status` is optional (`OPEN`, `CONFIRMED`, `DISMISSED`). |
| `POST /api/findings/{id}/confirm` | A reviewer agrees the finding is real. Body: `{"reviewedBy": "...", "reviewerRole": "...", "note": "..."}` |
| `POST /api/findings/{id}/dismiss` | A reviewer decides it isn't a real discrepancy. Same body; a note is required. |

A decision is final: reviewing a finding twice returns `409 Conflict`. There is no endpoint to edit or delete a finding. Errors come back as JSON with a readable `detail`.

- **Document upload and reading** (Read stage):

| Endpoint | What it does |
|---|---|
| `GET /api/aircraft/{msn}/assets` | The engines (and other assets) fitted to an aircraft, with their ids. |
| `POST /api/assets/{assetId}/documents` | Upload a status sheet (multipart: `file`, `sheetKind` = `CURRENT` or `LAST_ACCEPTED`). PDF, JPEG or PNG, up to 20 MB. The type is checked from the file's content, not its name. The same file can't be uploaded twice (`409`). |
| `GET /api/assets/{assetId}/documents`, `GET /api/documents/{id}` | List or show uploaded documents and their reading status. |
| `POST /api/documents/{id}/read` | Read the document with Claude in the background (`202`); the document goes `READING`, then `READ` or `FAILED`. Off unless `REDELIVERY_AI_ENABLED=true` (`503` otherwise). |
| `GET /api/documents/{id}/sheet` | The sheet that was read: every line with its checks' notes, AI confidence, source page and row |
| `GET /api/documents/{id}/file` | The original file, to compare with |
| `POST /api/sheets/{id}/accept` | A person accepts the sheet, so the rules can use it. Body: `{"reviewedBy": "...", "note": "...", "checkedLineIds": [...]}`. Refused (`400`) until every flagged line is listed as checked. |
| `POST /api/sheets/{id}/reject` | A person rejects the sheet; a note is required. The rejected sheet is kept, and the document can be read again. |
| `GET /api/documents/{id}/extractions` | Every reading attempt: model, effort, prompt version, tokens used, and the AI's answer exactly as returned (kept even if it isn't valid JSON). |

  Files are stored on disk under `backend/data/documents/` (set `DOCUMENT_STORAGE_DIR` to change it), named by their SHA-256; that folder is not committed. **Upload synthetic documents only**: reading sends the file to Anthropic's API.

  **How reading works ("AI proposes, code decides"):** Claude (`claude-opus-5-5` through the official Anthropic Java SDK) transcribes the sheet into a fixed JSON schema, copying values as printed and giving each line a confidence and a note. Java then checks everything before storing: the engine serial must match the engine the file was uploaded to, the date and every number must parse and fit, units must be known. A wrong engine, missing date or no lines fails the whole document; anything doubtful on a line (low confidence, a hand correction, a value that isn't a number, a duplicate part) marks that line `NEEDS_REVIEW`. The result is a new sheet `AWAITING_REVIEW`; the rules engine ignores it until a person accepts it.

  To turn reading on locally: sign in with `ant auth login` (or set `ANTHROPIC_API_KEY`), then start the backend with `REDELIVERY_AI_ENABLED=true`. Optional: `REDELIVERY_AI_MODEL`, `REDELIVERY_AI_EFFORT` (default `high`).

- **Findings page** (frontend): select an aircraft in the portfolio to open its page (`#/aircraft/DEMO-9001`). Run the checks, filter findings by status, compare the last accepted and current lines side by side with the changed value highlighted, open the evidence, and confirm or dismiss. Every decision has a final "this is final" step, and dismissing needs a note.

- **Upload and review screen** (frontend): upload a status sheet on the aircraft page, have it read, then compare the original with what was read, side by side. Flagged lines are highlighted with the reason, and each must be ticked as checked before the sheet can be accepted. Values can't be edited: a wrong reading is rejected and the document read again. The rules engine only ever uses accepted sheets.

> **No sign-in yet.** The reviewer's name is typed into the request and is not checked. Before this is used by anyone else, it must come from a signed-in user.

## Priority score

**Score = points for outstanding findings × how close the return is.** Plain arithmetic in Java, no AI, and the page shows every part of it.

| Finding | Open | Confirmed | Dismissed |
|---|---|---|---|
| Critical | 20 | 30 | 0 |
| Warning | 5 | 10 | 0 |

The multiplier is ×3 up to 90 days before the return (or overdue), ×2 up to 180, ×1.5 up to 365 and ×1 beyond that. 40 or more is High, 15 or more is Medium.

- **The weights are this project's own judgement,** not an industry standard. They are in `application.yml` under `redelivery.risk`.
- **It ranks aircraft; it is not a probability of delay,** and it covers only the life-limited parts on record.
- **Unknown never looks safe.** An aircraft shows "Not fully assessed" when an engine has no accepted current sheet, nothing to compare it with, or discrepancies nobody has raised yet.
- **Findings from older sheets stop counting** once a newer sheet is accepted and they no longer apply to it. The page says how many were left out.

### Review first

The portfolio page also lists every sheet waiting for review and every open finding, across all aircraft. Each is ranked by its own points × the same multiplier. A waiting sheet counts as an open critical finding (20 points), because nobody knows yet what it will show, and it comes before findings with the same urgency, because accepting it can replace them. It doesn't add to the aircraft's score.

### Cost of delay

On each aircraft's page: **days late × (daily rent + other daily costs)**, for a low, an expected and a high number of days. You enter every figure. The fields start empty because this project has no reliable public figures to suggest, and nothing is saved. It multiplies your assumptions; it doesn't predict how late an aircraft will be.

## Roadmap

- [x] Week 0: project skeleton
- [ ] Week 1: domain glossary, data model, synthetic data generator (glossary, data model and seed data done)
- [ ] Week 2: document reading (AI extraction; synthetic test documents done) and rules engine (first six rules done)
- [x] Week 3: risk scoring, cost of delay, portfolio dashboard
- [ ] Week 4: demo, write-up, results

## License

MIT
