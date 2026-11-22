# Blood Bank presentation guide

This application uses fictional data only and is not a clinical system. Start at <http://localhost:18440/bloodbank/operations>. Procedure times are shown in UTC. The bottom-right box shows the simulated date.

## Restore the starting point

In **Settings & clock**, select **RESET ALL BLOOD BANK DATA** and read the confirmation before proceeding. This irreversibly deletes **all** Blood Bank records and histories, including records you entered, and creates the fixture below. Other application schemas and reference data are not deleted. The simulated date and other settings are kept; shelf life is set to 40 days. Reset is available only in the local demo environment.

## Starting records

- `OP-PLANNED`: planned operation with two units required and one reserved (`U-RESERVED`), so one unit is short.
- `OP-RETURN`: scheduled yesterday, with three O-negative units reserved (`U-RETURN-1`, `U-RETURN-2`, `U-RETURN-3`). It is ready to complete with two transfusions and one return.
- `U-EXPIRING`: available O-negative unit expiring two days after the simulated date; `U-AVAILABLE`: available A-positive unit expiring 35 days after it.
- `U-QUARANTINE`: quarantined unit awaiting release; `U-DISCARDED`: discarded unit with history; `U-TRANSFUSED`: transfused for `OP-COMPLETED`.
- `D-REJECTED` has a rejected donation without a unit. `D-LOW` has a low-volume donation and discarded `U-LOW`; inspect its history. Accepted donation volumes vary slightly within the saved limits where those limits allow it. If the saved minimum is 1 mL, the low-volume example is a historical collection under a previously higher minimum.
- `D-ELIGIBLE` and `D-ATTEMPT`: donors with no earlier donation, ready for demonstrations.

## Suggested walkthrough

1. **Inventory and expiry:** open Inventory. Explain the statuses, expiry dates and coloured remaining-days indicators. Open a unit's handling history. Show that the quarantined unit is not available for assignment; release it after explaining the fictional testing step.
2. **Allocation and removal:** open Operations. Point out the one-unit shortage on `OP-PLANNED`; the assignment list shows only compatible available blood types, with expiry colours for the procedure date. Assign `U-EXPIRING`, then select it in **Remove assigned unit** and show the shortage and unit's history. Leave `U-RESERVED` assigned for the next step.
3. **Delay and expiry:** in the planned procedure's Edit dialog, choose the expiry date of `U-RESERVED` (30 days after the simulated date). The warning lists the affected reservation and eligible available replacements, including `U-AVAILABLE`. Confirm the change: the invalid reservation is released and a shortage appears. Assign `U-AVAILABLE` separately. No other operation is automatically changed.
4. **Donation and cooldown:** in Donations, show the existing rejected and low-volume examples. Record an accepted donation for `D-ELIGIBLE`, using the simulated current date and a volume within the configured limits. Its unit starts quarantined. Trying a second donation during cooldown is refused. For `D-ATTEMPT`, demonstrate a rejected attempt or, if the configured minimum exceeds 1 mL, a positive below-minimum collection.
5. **Corrections and retirement:** use Edit on an eligible donation to demonstrate an audited void; it disappears from ordinary lists but history is retained. A reserved, discarded or transfused unit cannot be voided. For a unit marked for discard, physical discard is irreversible. In Donors, click a donor code to open its record, edit the name or external donation date, and retire it after confirmation. The donor disappears from the new-donation selector but previous donations remain. Enter the same code in Add fictional donor and confirm reactivation of the original record; its cooldown is retained.
6. **Partial completion:** open `OP-RETURN`, choose Complete, and select exactly two of its three reserved units as transfused. Confirm, then find the unselected unit in Inventory: it is available again, with a returned event in its history. Inspect the two selected units' transfusion history. `OP-COMPLETED` is another already completed example.
7. **Settings:** show the shared rows-per-page control and shelf-life setting. Changing shelf life affects future units and colour thresholds, not existing expiry dates.

Actions modify the data. Use the reset above to restore the starting scenario before another presentation.
