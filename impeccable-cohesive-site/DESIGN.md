---
name: Relaybook
description: Shared visual decisions for the overview, comparison and contact form.
colors:
  paper: "#f8f7f3"
  ink: "#2b2b35"
  muted: "#565361"
  primary: "#2d2786"
  soft: "#eeedf8"
  white: "#ffffff"
  focus: "#5145c6"
  signal: "#e61e73"
rounded:
  control: "8px"
  ledger: "12px"
spacing:
  gap: "16px"
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.white}"
    rounded: "{rounded.control}"
    padding: "10px 15.2px"
---

## Overview

Relaybook uses a printed shift log as its visual reference: a warm page, graphite text and ruled data. The example handover is the only large indigo field on the overview. The feature table and form belong to the same site, but use the layout that fits their contents.

## Colors

Use indigo for the primary action, the sample handover and the comparison header. Use soft lavender for supporting areas, paper for the general page, and the magenta accent only on the small wordmark symbol. Identify states with words. Keep the focus outline separate from the element using its offset.

## Typography

Use system-ui for headings, body and controls. The main heading scales from 2.35rem to 4.375rem. Body copy starts at 1rem. Use heavier text for hierarchy and tabular digits for the handover time.

## Layout

Use the same max-width and side margins on both pages. The overview puts the example next to the introduction; the comparison keeps row and column labels together. At 45rem and below, the landing and form grids stack; the comparison preserves its three columns and wraps text. Check the real content at narrow widths.

## Shapes

Primary actions and form controls use the same 8px corner. The handover example uses 12px corners, rules and no shadow.

## Components

Use one primary action treatment across navigation steps and form submission, with a different label for each task. Use underlined text actions for secondary choices, and underline the active nav item. The form keeps visible labels, native validation and a text status; it never sends or saves input.

## Do's and Don'ts

Reuse the variables and shared selectors in site/site.css when adding a third page. Match controls that have the same role. Don't turn the table into marketing cards just to match the overview. Don't put information in color alone.
