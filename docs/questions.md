# Open questions

Questions to answer through practitioner conversations and further reading. Update with answers, the source and the date.

## The process today

1. When in the lease does the PRR actually start, and who triggers it?
2. Who does the LLP comparison: the lessor's records team, a technical consultant, or the lessee?
3. How long does one LLP status comparison take for one engine? For a whole aircraft?
4. What tools are used today: Excel, the lessor's own records system, a vendor platform (e.g. flydocs), or paper?

## The documents

5. In what format do lessees usually send LLP status sheets: PDF, scanned PDF, Excel, or exported from their maintenance system?
6. How much do sheet layouts differ between lessees and engine types?
7. What does the "last accepted status" look like on the lessor's side, and where is it stored?
8. Which other documents are needed to support a status sheet (disk sheets, shop visit reports, release certificates)?

## The problems

9. What discrepancies come up most often: swapped parts, wrong cycle counts, missing certificates, missing history?
10. Which discrepancies cause the longest delays at redelivery?
11. What does a redelivery delay cost a lessor per day (lost lease rent, storage, remarketing delay)?
12. How often is a physical inspection triggered because the records were incomplete?

## Building the tool

13. What would a records specialist need to trust a finding flagged by software? Which document, which line, which rule?
14. Would a risk ranking across the portfolio be useful, or does each aircraft get reviewed regardless?
15. What should the tool never do on its own, and always leave to a human?

## To check against the IATA guidance (my own reading, not AI)

IATA's terms forbid using its publications with AI tools, so these are answered by reading the guidance directly. Each one is an assumption the code currently makes; the claim numbers refer to `docs/data-model-research.md`. When answered, fill in the answer, the document and section, and the date, then tell Claude what to change.

16. **Status sheet header (claim 2):** does a status sheet normally state the engine's own TSN and CSN, and the thrust rating, in its header? The cycle rules need the engine CSN on both sheets and skip the check when it is missing.
    - Answer:
    - Source (document, section):
    - Date:
17. **Cycle gain (claim 6):** if an engine gained N cycles, should every LLP that stayed fitted have gained exactly N? Are partial cycles or per-part cycle factors used on A320-family engines, and how do they appear on a status sheet? The cycles gain mismatch rule is a WARNING with no tolerance until this is answered.
    - Answer: Yes for raw CSN. An LLP continuously installed on the same engine between two sheets should gain exactly the engine's EFC gain. LLP life is counted in whole engine flight cycles; the counting rule belongs to the type certificate holder (ALS/ESM), and no partial-cycle method was found for the CFM56-5B, LEAP-1A, V2500-A5 or PW1100G-JM. Remaining life is different: the LEAP-1A, PW1100G-JM and some CFM56-5B part numbers have thrust-dependent limits, and mixed-rating histories are pro-rated (e.g. CFM ESM 05-12-00 / TR 05-0223 per EASA AD 2014-0130), so remaining life need not fall one-for-one with cycles flown. Current V2500-A5 part numbers are uniform at 20,000 EFC.
      - Rule: tolerance 0 on the raw CSN gain (configurable ±1–2 only for a documented cut-off difference). Compare remaining-life changes separately, and accept a mismatch only with a reason (rating change, P/N or SB limit change, pro-rating, rounding).
      - Legitimate raw-CSN mismatches: install or removal in the period, off-wing time, certified records correction, cut-off mismatch, wrong counter (aircraft FC vs engine EFC vs module).
      - Part gain greater than engine gain, or a negative gain, without a certified correction: CRITICAL.
    - Confidence: high (whole-cycle counting, regulatory definitions); medium-high (which engines are thrust-dependent); medium (pro-rating mechanics, exception list); low-medium (status-sheet column layout; touch-and-go and ground-run counting not found publicly).
    - Source: FAA AC 33.70-1; EASA AD 2014-0130; Aircraft Commerce Issues 34, 50, 56, 123; IFS Maintenix prorated LLP documentation. Non-IATA public sources only. Full report with links: "LLP cycle gain and serial changes" (kept outside the repo).
    - Date: 2026-12-30
    - Status: **PENDING** my own check against the IATA guidance (deliberately excluded from this research) and against OEM ESM chapter 05 / ALS.
18. **Last accepted status (claim 11):** can a lessor's last accepted status exist without a source document (entered by hand from earlier records)? The data model allows it.
    - Answer:
    - Source:
    - Date:
19. **Calendar limits:** when counting calendar life, does the start day count? The calculator allows a difference of 1 day between the stated and calculated remaining days.
    - Answer:
    - Source:
    - Date:
20. **Serial changes:** which documents must support a part replacement (removal and installation records, the new part's back-to-birth history, release certificate) before a serial-number change can be accepted? This decides when the serial changed finding can be resolved, and whether an unsupported change should become CRITICAL.
    - Answer: Regulatory minimum (FAA 91.417, 43.10, AC 20-62E, draft AC 91-417; EASA M.A.305):
      1. a removal record of the outgoing serial, with its life status;
      2. an installation record and release to service (CRS) for the incoming serial, dated between the two sheets;
      3. a release certificate for the incoming part (FAA 8130-3 / EASA Form 1, or OEM conformity if new);
      4. the incoming part's CSN/TSN proven by actual records (estimates are not acceptable for LLPs);
      5. remaining life above zero against the correct part-number and thrust-rating limit.
      - Market and lessor expectation, not legally required (EASA says "back to birth" is not a regulatory term): full back-to-birth with birth document, a disk sheet from every prior operator, movement history with CSN and thrust rating at each install and removal, shop-visit status in and out, and an incident/accident clearance per operator. A non-military statement is commonly asked for (low confidence).
      - Severity: CRITICAL if item 2, 3, 4 or 5 is missing or fails, or the CSN doesn't reconcile (current CSN ≠ CSN at install + engine cycles since install). Lower (HIGH) if the regulatory set is present but the back-to-birth chain has gaps, or the incident statement or birth document is missing. MEDIUM for record-quality defects (signatures, date sequence) fixable by a correction letter.
    - Confidence: high (FAA/EASA regulatory elements); medium-low (market document set, now resting only on training and industry sources); medium (the CRITICAL/HIGH split is inferred: no rule text says outright that missing LLP history makes a part unairworthy).
    - Source: 14 CFR 91.417, 43.10; FAA AC 20-62E CHG 1; FAA draft AC 91-417 (Nov 2024, ARSA-hosted, a draft, not final); EASA Technical Records FAQ; Sofema. Non-IATA public sources only.
    - Date: 2026-12-30
    - Status: **PENDING** my own check against the IATA guidance (deliberately excluded) and against the specific lease return conditions. On 2026-12-30 the ASA sources (LLP Guidelines Manual draft v3.0 and Member Bulletin Aug 2019) were removed from this answer: ASA's related LLP guidance names IATA as author in its file details, so they may be IATA-derived. Nothing in the code depends on them; the CRITICAL severity rests on the FAA/EASA regulatory list.
21. **Life limit changes (claim 8):** how does the guidance expect a changed life limit (e.g. an OEM extension) to be shown and supported between two status sheets? Needed before building a "life limit changed" rule.
    - Answer:
    - Source:
    - Date:

## Still unclear from my reading

- (add points from the IATA guidance that didn't make sense)
