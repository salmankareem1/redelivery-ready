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
    - Answer:
    - Source:
    - Date:
18. **Last accepted status (claim 11):** can a lessor's last accepted status exist without a source document (entered by hand from earlier records)? The data model allows it.
    - Answer:
    - Source:
    - Date:
19. **Calendar limits:** when counting calendar life, does the start day count? The calculator allows a difference of 1 day between the stated and calculated remaining days.
    - Answer:
    - Source:
    - Date:
20. **Serial changes:** which documents must support a part replacement (removal and installation records, the new part's back-to-birth history, release certificate) before a serial-number change can be accepted? This decides when the serial changed finding can be resolved, and whether an unsupported change should become CRITICAL.
    - Answer:
    - Source:
    - Date:
21. **Life limit changes (claim 8):** how does the guidance expect a changed life limit (e.g. an OEM extension) to be shown and supported between two status sheets? Needed before building a "life limit changed" rule.
    - Answer:
    - Source:
    - Date:

## Still unclear from my reading

- (add points from the IATA guidance that didn't make sense)
