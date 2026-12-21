# RB Demo Clinical Comparison: Live StepIntoCDSi vs. Scripted Z45

**Checked:** December 21, 2026 (assessment date `20261221`)
**Live engine tested:** `https://informatics.immregistries.org/step/forecast` — StepIntoCDSi **5.3.3**, knowledge base **USA-CDC-CDSI v4.65**
**IIS-Sandbox baseline:** `origin/rb-demo` @ `fb8a596d` (Z45 hybrid calls StepIntoCDSi with Y-valued 99CDS observations and falls back to `RiskBasedScript` only on error or unsent conditions)
**StepIntoCDSI source inspected:** local repo `StepIntoCDSI` (`origin/master` `e5b43ac1`, `origin/develop` `090d6bd7`, version 5.4.0)

---

## Executive Summary

Testing all four `smm` / `docs/rb-demo/` Z45 scenarios directly against live StepIntoCDSi 5.3.3 uncovered **two high-risk clinical defects inside StepIntoCDSi itself** (neither is caused by `IIS-Sandbox`'s request formatting, and **both are still present on `StepIntoCDSI` `origin/master` and `origin/develop` 5.4.0**):

1. **Cross-antigen contraindication leak (`007=Y` and `278=Y` mark every vaccine group `Contraindicated`):** `DetermineContraindications.process()` loops over `dataModel.getContraindicationList()`, which flattens contraindications from *all* loaded antigen schedules instead of only the current antigen. Any observation that is an antigen-level contraindication for *one* vaccine group leaks onto *all 16* vaccine groups.
2. **Indication age windows ignored (`055=Y` pushes adult HepB out ~20 years to age 60):** `DataModelLoader` parses `<observationCode>` inside `<indication>` but discards `<beginAge>` and `<endAge>`. For a 38- or 40-year-old unvaccinated healthcare worker, Step activates `HepB risk 3-dose series` (which CDC CDSi restricts to `beginAge=60 years`) and selects it over the Standard adult series, delaying HepB Dose 1 from **due now** to **age 60 (2046/2048)**.

A third, lower-severity finding is **Influenza seasonal projection in 5.3.3 / CDSi v4.65**: a flu shot from `2025-11-15` still evaluates as `Complete` on `2026-12-21` because 5.3.3 lacks `origin/develop`'s seasonal date projection (`511370b3`) and CDSi v4.66 (`090d6bd7`).

**Bottom line:** Upgrading `sabbia` from 5.3.3 to current `origin/develop` (5.4.0) will **not** fix the `007=Y`, `278=Y`, or `055=Y` HepB bugs. Step 5 (a targeted `StepIntoCDSI` fix + deploy) is required before live Z45 clinical output is safe for pregnancy, RSV infant, or healthcare-worker demos.

---

## Root Cause Analysis

### 1. Why `007=Y` and `278=Y` Return `Contraindicated` for All Vaccine Groups (High Risk)

- **IIS-Sandbox request is valid:** `StepForecastConnector` sends `observationCode1=007&observationCode2=170&observationDate2=20260701` (pregnancy) and `observationCode1=278` (RSV infant). Direct `GET` calls to `https://informatics.immregistries.org/step/forecast` with those exact parameters reproduce the identical all-`Contraindicated` response.
- **What CDC CDSi v4.65 Supporting Data actually defines:**
  - **`007` (Pregnant):**
    - Antigen-level (`<vaccineGroup>`) contraindication on **HPV, Measles, Mumps, Rubella, Varicella** (all ages).
    - Vaccine-level (`<vaccine>`) contraindication on **Influenza** (CVX `111`, `333` LAIV only) and **Orthopoxvirus** (CVX `75`).
    - Risk series **indication** on **Pertussis** (`Pertussis risk 1-dose series`, Dose 1 interval from observation `170`: `min=27 weeks`, `earliestRec=27 weeks`, `latestRec=36 weeks`) and **RSV** (`RSV risk pregnant 1-dose series`, Dose 1 interval from observation `170`: `min=32 weeks`, `earliestRec=32 weeks`, `latestRec=37 weeks`).
  - **`278` (Birth mother received RSV vaccine during pregnancy):**
    - Antigen-level (`<vaccineGroup>`) contraindication on **RSV only** (`beginAge=0 days`, `endAge=8 months`).
- **The bug in `StepIntoCDSI`:**
  - `DataModelLoader.readContraindications(schedule, doc)` loads each antigen XML's contraindications into its own `Schedule.getContraindicationList()`.
  - `DataModel.getContraindicationList()` (`DataModel.java:597-603`) returns the **flattened union of every `Schedule`'s contraindications across all loaded antigens**.
  - `DetermineContraindications.process()` (`DetermineContraindications.java:118-146`, introduced in commit `8eefce29`) iterates over `dataModel.getContraindicationList()` without filtering to the current patient series's antigen/schedule. (By contrast, `DetermineEvidenceOfImmunity.java:53` properly scopes to `dataModel.getForecast().getAntigen().getImmunityList()`.)
  - Consequently, Table 7-5 matches `007` (from HPV/MMR/Varicella) or `278` (from RSV, when age < 8 months) during **every** antigen's evaluation, Table 7-7 sets `PatientSeriesStatus.CONTRAINDICATED`, and Table 7-10 (`DetermineForecastNeed`) marks every non-complete vaccine group `Contraindicated`.
  - Why FITS did not catch it: as `8eefce29` noted, FITS fixtures do not encode patient observations, so contraindications never fired in FITS regression runs.
- **Confirmed on `origin/master` (`e5b43ac1`) and `origin/develop` (`090d6bd7`):** Both `DataModel.getContraindicationList()` and `DetermineContraindications.process()` are unchanged on 5.4.0.

### 2. Why `055=Y` Pushes Adult HepB Out to Age 60 (High Risk)

- **What CDC CDSi v4.65 Supporting Data defines for `055` (Health care personnel):**
  - Risk series indication on **HepB** (6 risk series, all with `<beginAge>60 years</beginAge>`, because adults 19–59 are already covered by universal Standard HepB).
  - Risk series indication on **Measles, Mumps, Rubella** (`<beginAge>18 years</beginAge>`, 2-dose risk series).
  - No contraindications in any antigen (which is why `055` does not trigger Bug #1).
- **The bug in `StepIntoCDSI`:**
  - `DataModelLoader.java:528-548` reads only `<observationCode>` inside `<indication>` and ignores `<beginAge>` and `<endAge>`.
  - In `SelectRelevantPatientSeries` (`LT54`), `CALCDTIND_1` and `CALCDTIND_2` receive `null`, fall back to `PAST`/`FUTURE`, and treat every age-gated indication as active at all ages.
  - For a 38- or 40-year-old unvaccinated healthcare worker, Step activates `HepB risk 3-dose series` (Dose 1 `minAge=60 years`) and selects it over the Standard series, changing HepB from **`due` now** to **`due later` on the patient's 60th birthday (2046/2048)**.
  - Verified with a 62-year-old control patient (`DOB=19641221`): with `055=Y`, Step forecasts `HepB status due dose 1 due 12/21/2024` (age 60), confirming the risk series is selected and its Dose 1 age is 60 years.
- **Confirmed on `origin/master` and `origin/develop` (5.4.0):** `DataModelLoader.java:528-548` still drops `<beginAge>` and `<endAge>`.

### 3. Observation `170` (Onset of Pregnancy) Handling

- `StepIntoCDSI` **does** implement `CALCDTINT-9` (`Interval.java:196-214`) using `PatientObservation.getObservationDate()` for `<fromRelevantObs><code>170</code></fromRelevantObs>`.
- Sending `observationCode1=170&observationDate1=20260525` *alone* (without `007`) does not trigger Bug #1, but also does not activate the Pertussis/RSV pregnancy risk series because those series require indication `007`.
- Once Bug #1 is fixed in `StepIntoCDSI`, `007=Y` + `170=<date>` should natively drive both Pertussis (27–36 weeks) and maternal RSV (32–37 weeks) via `CALCDTINT-9` (to be verified after the Step fix).

---

## Scenario-by-Scenario Comparison (Eval Date: `2026-12-21`)

| Scenario | Patient & History | Conditions Sent to Step | Old Scripted Z45 (`RiskBasedScript`) | Live Step 5.3.3 (No Observations Baseline) | Live Step 5.3.3 (With Scenario Observations) | Clinical Assessment |
|---|---|---|---|---|---|---|
| **1. Pregnancy / Tdap** (`docs/rb-demo/`: Maria, DOB `1995-04-12`, F; 1 MMR `2015-06-01`) | Age 31, F; 1 MMR | `007`, `170=20260701` (24.7 wks) | **Tdap (115)** `On schedule`, `High-Risk`, window `2027-01-06`–`2027-03-10` (27–36 wks); echoes `007`, `170` | 7 due/due-later (HepB, HPV, COVID-19, Varicella, Pertussis dose 7, Zoster later, Flu later); MMR `Complete`; RSV `Aged Out` | **15/16 groups `Contraindicated`** (incl. Pertussis, RSV, Flu, COVID-19, HepB); only MMR `Complete` | **BROKEN (Bug #1).** Pertussis, RSV, Flu (inactivated), COVID-19, HepB must not be contraindicated. |
| **1b. Pregnancy / Tdap** (`smm` `RbDemoServlet` rep.: DOB `1998-12-21`, F; 2 MMR, Tdap `2017-12-21`) | Age 28, F; 2 MMR, Tdap 9y ago | `007`, `170=20260525` (30 wks) | **Tdap (115)** `On schedule`, `High-Risk`, window `2026-11-30`–`2027-02-01` (open now) | 7 due/due-later (Pertussis `due later` `12/21/2027`, Flu `due later` `12/21/2026`); MMR `Complete`; RSV `Aged Out` | **15/16 groups `Contraindicated`**; only MMR `Complete` | **BROKEN (Bug #1).** Expected: Pertussis due now (27–36 wks), maternal RSV due at 32–37 wks, HPV/Varicella contraindicated, LAIV contraindicated (inactivated Flu still due). |
| **2. RSV Infant** (`docs/rb-demo/`: Baby, DOB `2026-09-15`, M; no doses) | Age ~3.2 mo, M; 0 doses | `278` | **RSV-mAb (306)** `Immune` (`LA27183-5`), `Routine`, no dates; echoes `278` | **16/16 groups due/due-later** (Polio, HepB, Pneumococcal, Hib, Rotavirus, Pertussis, RSV due now; 9 due later) | **16/16 groups `Contraindicated`** | **BROKEN (Bug #1).** RSV `Contraindicated` matches CDSi 4.65 (differs from scripted `Immune`), but all 15 routine infant vaccines are falsely contraindicated. |
| **2b. RSV Infant** (`smm` `RbDemoServlet` rep.: DOB `2026-11-09`, M; HepB `2026-11-09`) | Age 42d, M; birth HepB | `278` | **RSV-mAb (306)** `Immune` (`LA27183-5`), `Routine` | **16/16 groups due/due-later** (HepB dose 2 & RSV dose 1 due now; 14 due later) | **16/16 groups `Contraindicated`** | **BROKEN (Bug #1).** Same leak across all 15 non-RSV infant vaccine groups. |
| **3. Healthcare Worker** (`docs/rb-demo/`: Harold, DOB `1988-02-15`, M; 1 MMR `2010-01-01`) | Age 38, M; 1 MMR | `055` | **HepB (45)** `On schedule` (`High-Risk`); **Influenza (88)** `On schedule` (`Routine`, today..+90d); echoes `055` | 7 due/due-later (**HepB due now** `02/15/1988`, Flu `due later` `12/21/2026`); **MMR `Complete`** | 8 due/due-later: **MMR flips to `due dose 2`** (good!); **HepB flips to `due later 02/15/2048`** (bad!); Flu `due later 12/21/2026` | **MIXED (Bug #2).** MMR 2-dose HCW rule works as expected, but HepB is falsely delayed 22 years to age 60. |
| **3b. Healthcare Worker** (`smm` `RbDemoServlet` rep.: DOB `1986-12-21`, M; 2 MMR, Tdap 5y, Flu `2025-11-15`) | Age 40, M; 2 MMR, Tdap, prior-season Flu | `055` | **HepB (45)** `On schedule` (`High-Risk`); **Influenza (88)** `On schedule` (`Routine`) | 6 due/due-later (**HepB due now** `12/21/1986`); MMR `Complete`; **Influenza `Complete`** | 6 due/due-later: **HepB flips to `due later 12/21/2046`** (bad!); MMR `Complete`; **Influenza `Complete`** | **MIXED (Bug #2 + seasonal gap).** HepB delayed 20 years to age 60; prior-season `2025-11-15` Flu still marked `Complete` under 5.3.3/v4.65. |
| **4. Unknown Code** (`docs/rb-demo/`: Una, DOB `1990-07-07`, F; 1 MMR `2010-01-01`) | Age 36, F; 1 MMR | `055` only (`999` filtered out by `IIS-Sandbox` -> `ERR 207/2207`) | Same as HCW + `ERR 207/2207` warning for `999` | 7 due/due-later (HepB due now; MMR `Complete`) | Same as Harold: **MMR `due dose 2`**, **HepB `due later 07/07/2050`**; direct Step call with `999` returns **HTTP 500** (correctly blocked by `IIS-Sandbox`) | **ERR handling works; inherits Bug #2** for `055` HepB. |
| **Extra scripted codes** (`045` Yellow Fever, `059` HepA; DOB `1988-02-15`, M) | Age 38, M; 0 doses | `045` / `059` (tested separately) | `045` -> Yellow Fever (37); `059` -> HepA (85) | Yellow Fever absent; HepA `Aged Out` | `045` -> **Yellow Fever `due dose 1`**; `059` -> **HepA `due dose 1`** (0 contraindications) | **Works for adults** (note: Bug #2 would still ignore `045`'s `9 months` and `059`'s `19 years` `beginAge` for young children). |

---

## Structural Differences Between StepIntoCDSi and RB CDS v0.3 Scripted Responses

Even after StepIntoCDSi Bugs #1 and #2 are fixed, Step's plain-text `/forecast` output differs from the scripted Z45 table in four ways:

1. **Full routine + risk forecast vs. condition-only rows:** Step returns all 16 vaccine groups (plus dose evaluations for historical shots), whereas `RiskBasedScript` returned only 1–2 rows for the queried condition.
2. **No `30982-3` (Reason for Recommendation) or `99999-9` (Vaccine Recommendation Category):** Step's text output does not emit `High-Risk`/`Routine`/`SCDM` categories or echo the triggering condition code (`007`, `170`, `278`, `055`) per forecast group.
3. **RSV infant status (`278=Y`):** CDC CDSi v4.65 models `278` as `Contraindicated` (`LA4216-3`), whereas `RiskBasedScript` returns `Immune` (`LA27183-5`) with CVX `306` ("RSV-mAb (nirsevimab) - not needed").
4. **Known-but-unused codes (`016`, `023`, `024`, `053`, `056`, `057`, `058`):** Because Step 2 sends every Y-valued CDSi observation code to Step, those codes now go to Step instead of producing `ERR 207/8` ("not considered").

---

## Needs Chris's Review

1. **Approve Step 5 (`StepIntoCDSI` fix + `sabbia` upgrade):**
   - **Bug #1 (High Risk):** Scope `DetermineContraindications.process()` to the current patient series's antigen/schedule contraindications instead of `dataModel.getContraindicationList()`, with multi-antigen observation tests covering `007` and `278`.
   - **Bug #2 (High Risk):** Parse `<beginAge>` and `<endAge>` on `<indication>` in `DataModelLoader.java:528-548`, with a test confirming a 38-year-old with `055` stays on Standard HepB (due now) while a 62-year-old activates the HepB risk series.
   - **Seasonal projection / v4.66:** Upgrading `sabbia` `/step` from 5.3.3 to 5.4.x + CDSi v4.66 (once Bugs #1 and #2 are fixed) also resolves the prior-season Influenza `Complete` issue in the HCW scenario.
2. **Short-term mitigation on `rbdemo` before Step 5 lands:**
   - Live `rbdemo` currently runs Step 2 (`fb8a596d`), which sends `007`, `170`, `278`, and `055` to `sabbia` Step 5.3.3 — so live Pregnancy and RSV Infant Z45 queries currently return all-`Contraindicated`, and live HCW Z45 queries push HepB to age 60.
   - Should `rbdemo` stay as-is until Step 5 fixes `sabbia` `/step`, or temporarily fall back to `RiskBasedScript` for `007`/`278`/`055` (or all Z45)?
3. **Which scripted rules / OBXs should stay long-term once Step is fixed?**
   - **Recommendation:** Retire the scripted clinical rows for `007`/`170`, `278`, `055`, `045`, and `059` once StepIntoCDSi Bugs #1 and #2 are fixed (keep `RiskBasedScript` only as the Step-down fallback, or remove fallback if unwanted).
   - **Open clinical/spec decisions:**
     - **RSV infant (`278=Y`):** Accept CDSi's `Contraindicated` (`LA4216-3`) status for RSV, or keep/overlay `Immune` (`LA27183-5`) / `Not Recommended` (`LA4695-8`) per v0.3 Table 13?
     - **`30982-3` (Reason) and `99999-9` (Category: `High-Risk`/`Routine`):** Leave omitted from Step-backed Z45 responses, or annotate Step's forecast groups in `IIS-Sandbox`?
4. **Docs updates (`docs/RB-DEMO-LIMITATIONS.md` and `docs/rb-demo/OPEN-ITEMS.md`):**
   - Both still describe Z45 as fully scripted with no forecaster call. Once you confirm the direction on items 1–3 above, we can update both docs to reflect the Step 2 Z45 hybrid behavior and the StepIntoCDSi findings.
