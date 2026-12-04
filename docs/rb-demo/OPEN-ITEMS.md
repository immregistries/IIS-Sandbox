# RB demo: open items and assumptions

Built on "Enabling Risk-Based Clinical Decision Support (CDS) through HL7 V2 Query and Response",
technical guidance v0.3 (draft, month TBD 2027). This list is what the draft does not settle, and
what the demo had to guess. Each item says what the demo does today, so it is easy to change when
the spec firms up. The "v0.3" column updates the November 2, 2026 decisions against this draft.

The sample `rsp/` files are captured from the demo writer. They are not copies of the v0.3 example
Z42, which is still unfinished and should not be treated as a gold message.

## Gaps in the draft spec

| # | Gap | What the demo does | v0.3 |
|---|---|---|---|
| 1 | **99CDS vs 99CDC.** The local code system for contextual conditions was written both ways in earlier drafts. | Sends and echoes `99CDS`. The IIS accepts `99CDC` on input as well. Any other system is unrecognized (ERR 207/2207) and the condition is ignored. | **Settled:** `99CDS` is the only local code system (IZ-RB-06). The `99CDC` typo is gone from the spec. (IIS still tolerantly accepts `99CDC`.) |
| 2 | **Disposition.** Earlier notes said the Disposition section might be cut. | Four-way disposition is implemented. (1) Forecast impacted: a reason OBX in each affected vaccine group. (2) Understood, supplied, no impact (for example a Y/N condition sent as `N`): omitted from the RSP. (3) Understood, but not considered by the script (known Table 7 codes with no rule: 016, 023, 024, 053, 056, 057, 058): warning ERR at `OBX^n`, ERR-3 `207`, ERR-5 `8^Data was ignored^HL70533`. (4) Unrecognized or invalid code or code system: warning ERR at `OBX^n^3`, ERR-3 `207`, ERR-5 `2207^Invalid value set^HL70533`, ERR-6 echoes the identifier with `\S\` escaping. Date and value validation ERRs are not implemented. | **Not cut.** v0.3 specifies these four outcomes. Unused script codes follow the detailed section ("not considered"), not the intro wording that also mentions a "no impact" ERR. Date/value validation ERRs (Table 12: 101/7, 207/2, 207/1, 207/2100) are later work, not built. |
| 3 | **No LOINC for the Vaccine Recommendation Category.** Values are Routine, SCDM, High-Risk in 99VRC. | Placeholder OBX-3 `99999-9^Vaccine Recommendation Category^LN` and concept codes `Routine`, `SCDM`, `High-Risk` in 99VRC (not the earlier `R` / `S` / `H` abbreviations). Constants are in `RiskBasedForecast` and `RiskBasedScript`. | **Partly settled:** the concept codes are the names. LOINC assignment is still underway; the `99999-9` placeholder stays until one is assigned. |
| 4 | **30982-3 label.** The draft shows `Reason for Recommendation`; official LOINC names differ. | Sends `30982-3^Reason for Recommendation^LN`, as in the v0.3 section title. | **Open.** Per loinc.org, long name is `Reason applied by forecast logic to project this vaccine`, short name `Reason applied to project this vaccine`. |
| 5 | **QPD-1.2 text.** Earlier drafts mixed the longer conformance-table wording with a shorter example. | The query (smm-tester) and the RSP use `Request Evaluated Immunization History and Risk-Based Forecast`. The IIS does not look at the text, only at MSH-21 (and echoes the QPD it received unchanged). | **Settled:** IZ-RB-03 SHALL is the longer text. The example QBP still uses the shorter `Request Evaluated History and Risk-Based Forecast`; that is a workgroup note, not a demo change. |
| 6 | **Persistence rule.** | Not stored as patient data. Conditions only shape the one response. The full Z45, conditions included, is still saved in the sandbox message log (`message_received`). | **Decided**, and stated more strongly: SHALL NOT store conditions in longitudinal records; SHALL remove temporary copies; MAY keep audit metadata; SHALL minimize or exclude condition values from routine audit records. Redacting the message log is later work, not built. |
| 7 | **ERR codes** for unknown or unusable contextual conditions, without rejecting the query. | Unrecognized: `ERR||OBX^n^3|207^Application internal error^HL70357|W|2207^Invalid value set^HL70533|<escaped OBX-3>||message`. Not considered: the same ERR-3, ERR-5 `8^Data was ignored^HL70533`, location `OBX^n`. One ERR per such condition, MSA stays `AA`. | **Specified** in the Disposition section and Table 12. The demo matches unrecognized and not-considered. Date/value validation ERRs are not built. |
| 8 | **Example RSP.** Order of OBXs inside a recommendation group, where the reason OBX goes, and how multiple reasons repeat. | Per group (sub-ID): vaccine type, status, one reason per condition, category, schedule used, then dates last. Reasons carry `code^description^99CDS` (no value). Sample `rsp/` files are captured from this writer. | **Arrived but unfinished.** v0.3 includes a "Risk-Based RSP Example". It is still a draft: the heading is "Create example from patient in query example", QAK/QPD say Z44 not Z45, set IDs 40–42 are reused, meningococcal (CVX 108) is marked Immune with a varicella SNOMED reason, and the pregnancy forecast is CVX 139 Td Only. Useful as a layout hint only; do not copy its content. |

## Assumptions the demo made (scripted, not clinical advice)

* **The forecast is scripted.** `RiskBasedScript` maps condition codes to fixed recommendations. The IIS Sandbox does not call
  LoneStar/ICE for Z45. A hybrid (real baseline forecast plus risk-based changes) is not done.
* Pregnancy (007 with onset date 170): Tdap (CVX 115), earliest/recommended 27 weeks and latest 36 weeks after the onset date.
  v0.3 names 170 "the estimated date of conception"; the demo still labels it "Onset of pregnancy" in the script table and
  sample queries (and echoes that text in the reason OBX). The example RSP's pregnancy row is Td Only (CVX 139); the demo
  keeps Tdap until the workgroup says otherwise. 27 to 36 weeks is only the usual Tdap window.
* RSV infant (278): shows the "nirsevimab not needed" case as CVX `306`, status Immune, category Routine, with a homemade
  CVX label. Table 13 now allows Not Recommended (`LA4695-8`) as a MAY status. Status and label stay as they are until the
  workgroup answers.
* Healthcare personnel (055): HepB (High-Risk) and influenza (Routine). Rows for 045 (Yellow Fever) and 059 (HepA) exist to show
  the table is data driven. Other known codes (016, 023, 024, 053, 056, 057, 058) are "not considered" (ERR 207/8).
* A Y/N (`ID`) condition with `N` is accepted and has no effect (no-impact, omitted). A date (`DT`) condition is used when the value is present.
* Status in series uses the LA codes from the draft (LA13421-5 Complete, LA13422-3 On schedule, LA27183-5 Immune,
  LA4216-3 Contraindicated). `59779-9` schedule used is `VXC16^ACIP^CDCPHINVS`.
* Date LOINCs follow v0.3 Table 11: `59777-3` is Latest date and `59778-1` is Overdue date. The script sends `59777-3` for the
  end of a window and never sends `59778-1`.
* The IIS answers Z45 with Z42 for a match and Z33 for no match. Z31 (candidate list) is a valid Z45 outcome in v0.3 but is
  not used by the demo. Processing flavors (ORANGE, COCONUT) are ignored for Z45.
* OBX-4 in the query is the sub-ID that smm-tester numbers 1..n. The IIS does not interpret it.

## Not done yet / for later

* Done 2026-11-02: Z45 conditions are a form field on smm-tester Manual Query (with scenario quick-picks), and an RB Demo page (Send > RB Demo) generates a patient, sends a VXU, then sends the Z45 query.
* No Z45 scenario for a candidate list (Z31).
* Date and value validation ERRs (invalid, illogical, or future-where-impermissible dates; required field missing) are not built.
* Condition values in `message_received` are not redacted.
* No richer canned pregnancy RSP (for example MMR contraindicated and LAIV contraindicated) beyond the current Tdap window.
* IIS Sandbox `dev` (Spring/FHIR rewrite) was not touched. The demo lives on the older `master` code.
