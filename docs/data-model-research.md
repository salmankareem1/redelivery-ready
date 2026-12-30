# Data model research (Day 3)

Purpose: check the domain assumptions behind the Day 3 data model against public sources **before** the schema is written.
Date: 2026-12-09. Method: web search plus reading the sources listed at the end. Every claim gets a verdict and a source.

## Verdicts

| Verdict | Meaning |
|---|---|
| **Confirmed** | A source read for this note supports it. |
| **Corrected** | A source contradicts or refines the original assumption. |
| **Partly supported** | Indirect support only; still needs a direct source. |
| **Unverified** | No source read. Treat as an assumption. |

## Sources deliberately not read

IATA's terms of use prohibit using its publications with AI tools, including for summaries or analyses. This is also the project rule in `docs/glossary.md`. These were therefore **identified by title page only** and not read, and no downloaded copies were kept:

- IATA, *Guidance Material and Industry Framework for LLP & TCC Traceability Documentation*, Edition 2, September 2026.
- IATA, *Guidance Material and Best Practices for LLPs Traceability*, 1st edition (2020).
- *Guidelines for LLP Movement History Sheet* (hosted by ASA; PDF metadata names IATA as author).

Salman checks the model against these directly, outside any AI tool. They are the most likely source for status-sheet header fields (claim 2) and accumulation counting (claim 6).

Sources that could not be fetched: FAA AC 33.70-1 (HTTP 403), the University of Limerick record of Flanagan et al. (403), and the 2002 Federal Register rule on life-limited parts (redirect to an unblock page).

## Claims checked

### 1. LLP records are a regulatory requirement, kept with the aircraft: **Confirmed**
14 CFR 91.417(a)(2)(ii) requires records of "the current status of life-limited parts" for each airframe, engine, propeller, rotor and appliance. Paragraph (b)(2) says these records transfer with the aircraft when it is sold. [S1]
*Model impact:* none. It confirms why status sheets are central.

### 2. Status sheets show the engine's own TSN/CSN in the header: **Partly supported**
EASA M.A.305 (as quoted in [S3]) requires component records to show the life limitation, total hours, accumulated cycles or calendar time, and remaining life. No source read for this note shows a status-sheet **header** layout.
*Model impact:* keep `asset_tsn` / `asset_csn` on `llp_status_sheet`, **nullable**, storing what the sheet states. Do not make the cycle-consistency rule depend on them until confirmed.

### 3. LLP life is counted in cycles: **Corrected (broadened)**
Engine LLP lives are stated in engine flight cycles (EFC) [S5][S6]. In general, though, life limits can be flight hours, cycles, landings or calendar time [S3][S4]. Landing gear is tracked by hours, cycles and landings as applicable, and is both hard-time and life-limited [S4].
*Model impact:* add `limit_unit` (`CYCLES` / `HOURS` / `LANDINGS` / `CALENDAR_DAYS`) to `llp_record`. Name the numbers generically (`life_limit`, `used`, `remaining`), or keep the cycle names and add a separate calendar limit. **Decision needed.**

### 4. LLPs are grouped by engine module: **Confirmed (CFM56-5B)**
The CFM56-5B has its LLPs in four main modules: fan/LPC (booster), HPC, HPT and LPT. In 2020 that was 19 parts [S6]; the 2007 analysis counts 18 [S5].
*Model impact:* keep `module` on `llp_record`, but **nullable free text**. Landing gear and APU parts don't use engine modules.

### 5. The number of LLPs per engine is fixed: **Corrected**
The count differs by source and date (18 vs 19), and some -5B variants have extra life-limited parts (certain turbine rear frame and LPT case part numbers) [S5][S6].
*Model impact:* never hard-code a parts list. "Missing part" rules compare against the **last accepted sheet**, not a fixed catalogue.

### 6. If the engine gained N cycles, every LLP that stayed installed gained N: **Unverified, with known exceptions**
> **Update 2026-12-30:** answered in `docs/questions.md` Q17 from non-IATA public sources: yes for **raw CSN**, with zero tolerance (whole engine flight cycles, no public partial-cycle method). Remaining life is a separate matter (thrust-rating pro-rating, see claim 7). Pending the owner's IATA check.

OEMs distinguish full and partial cycles, and some tracking systems convert them using per-part factors [S7][S8]. Those are secondary sources (a patent and a forum post), not OEM manuals. The rule is plausible but **not safe to enforce strictly**.
*Model impact:* none to the schema. The rules engine must treat a mismatch as a **finding for human review**, with a tolerance, never as an error. Source this rule properly before building it.

### 7. Life limits depend on the engine's thrust rating: **Corrected**
> **Update 2026-12-30 (supersedes the "no source" statement below):** for the A320 family this depends on the engine. The LEAP-1A and PW1100G-JM have thrust-dependent LLP limits, and some CFM56-5B part numbers do too (e.g. a -5B3 LPT stage 3 disk); current V2500-A5 part numbers are uniform. Parts with a mixed-rating history are pro-rated (EASA AD 2014-0130 for the CFM56-5B, using the ESM procedure), so **limit − used = remaining does not always hold**. See `docs/questions.md` Q17. Pending the owner's IATA check.

For the CFM56-5B, the life limit depends on the **part number installed**. Each LLP position can have up to 13 part numbers with different lives [S5]. Thrust rating mainly affects wear and EGT margin, and the -5B variants share hardware: the rating is changed in the engine control software, and engines are re-rated during their life [S5][S6]. No source read for this note says thrust rating changes an LLP's life limit.
*Model impact:*
- `life_limit` stays per `llp_record`, as stated on the sheet. Don't derive it from the engine.
- `thrust_rating` can change over the engine's life, so add it to `llp_status_sheet` (as stated at that date). The value on `asset` is only the latest known rating.

### 8. Life limits change over time: **Confirmed**
CFM extends LLP lives based on service experience and publishes notices listing current and projected limits per part number [S5].
*Model impact:* a different `life_limit` between the accepted and current sheets can be **legitimate**. A rule should flag it as information to check, not as an error.

### 9. The limiting LLP drives shop visits: **Confirmed**
LLP expiry is the main removal driver for many -5B engines [S6].
*Model impact:* none now. Useful later for the risk scoring in the Decide stage.

### 10. Serial-number mismatches and missing history are real records problems: **Confirmed**
- Records can list a different serial number from the part actually fitted [S9].
- Hours, cycles and landings history is not always available [S3][S9].
- Service-bulletin kits may come with one release certificate that doesn't list each LLP serial number [S9].

*Model impact:* supports the "swapped part" and "missing history" rules. Supports `source_page` / `source_line` evidence on each record.

### 11. A lessor may enter a last accepted status by hand, without a document: **Unverified**
This is an assumption. Making `document_id` nullable is harmless either way: the seed data has no files.

### 12. PRR process facts from Flanagan et al. (2026): **Partly supported**
Bibliographic details and abstract only, via search results: volume 135, article 103030; a single case study at a large lessor; DMAIC; cycle time cut from 65 to 16 days. The full text was not read.
*Model impact:* none yet. Worth reading in full for the workflow (who reviews, what gets compared).

## Summary of changes to the Day 3 review

| Earlier suggestion | Change after research |
|---|---|
| Move TSN/CSN to the sheet | Keep, but **nullable** and "as stated". Don't build rules on it yet (claim 2). |
| Rename `cycles_used` → `csn` | Reconsider: life may be in hours, landings or calendar time (claim 3). |
| Thrust rating changes life limits | **Withdrawn** (claim 7). Add `thrust_rating` to the sheet instead. |
| Cycle-consistency rule | Not a schema matter. Rule needs sourcing and a tolerance (claim 6). |
| (new) | Add `limit_unit` to `llp_record` (claim 3). |
| (new) | `module` is nullable free text (claim 4). |
| (new) | No fixed LLP list. Compare against the accepted sheet (claim 5). |
| (new) | Life-limit change between sheets = information, not an error (claim 8). |

## Sources

- [S1] 14 CFR 91.417, Maintenance records. Cornell LII. https://www.law.cornell.edu/cfr/text/14/91.417
- [S3] SAS Sofia, *Aircraft technical records: back to birth and life limited part considerations* (2021). https://sassofia.com/blog/aircraft-technical-records-back-to-birth-and-life-limited-part-considerations/
- [S4] SAS Sofia, *Aircraft lease management considerations: landing gear* (2022). https://sassofia.com/blog/aircraft-lease-management-considerations-landing-gear/
- [S5] Aircraft Commerce, *CFM56-5A/-5B maintenance analysis & budget*, Issue 50 (Feb/Mar 2007). https://aircraft-commerce.com/wp-content/uploads/aircraft-commerce-docs/Aircraft%20guides/CFM56-5A-5B/ISSUE%2050-CFM56-5A-5B%20MTCE.pdf
- [S6] Aircraft Commerce, *CFM56-5B maintenance management & SV inputs*, Issue 128 (Feb/Mar 2020). https://aircraft-commerce.com/wp-content/uploads/aircraft-commerce-docs1/General%20Articles/2020/128_MTCE.pdf
- [S7] US patent application 2007/0016818, engine cycle tracking (full/partial cycles). https://uspto.report/patent/app/20070016818
- [S8] PPRuNe forum post quoting an engine manual's cycle definitions (anecdotal). https://www.pprune.org/7061332-post720.html
- [S9] Duncan Aviation, *Inaccurate landing gear records can cost you more than you think* (2026). https://duncanaviation.aero/intelligence/inaccurate-landing-gear-records-can-cost-you-more-than-you-think
- Flanagan, Nash, Kourousis & Hunt (2026), Journal of Air Transport Management 135, 103030. https://doi.org/10.1016/j.jairtraman.2026.103030 (abstract only, via https://trid.trb.org/View/2694588)

(S2, the 2002 Federal Register rule, could not be fetched and is not cited.)
