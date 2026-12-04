# Redelivery Ready

An open-source learning project: a tool that reads aircraft life-limited part (LLP) records, checks them against rules, and helps a lessor see which lease returns are at risk and what that could cost.

> **Status:** Day 1 of a 30-day build. Skeleton only.
> **Data:** everything in this repository is synthetic. No real lessor, lessee, aircraft or maintenance records are used.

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
# 1. Database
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

## Roadmap

- [x] Week 0: project skeleton
- [ ] Week 1: domain glossary, data model, synthetic data generator
- [ ] Week 2: document reading (OCR + AI extraction) and rules engine
- [ ] Week 3: risk scoring, cost of delay, portfolio dashboard
- [ ] Week 4: demo, write-up, results

## License

MIT
