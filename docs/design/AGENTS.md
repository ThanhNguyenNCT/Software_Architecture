# docs/design/ — Stack decisions and UI design

## Files

| File | What | Authority |
|---|---|---|
| `tech-stack.md` | M2 code architecture and stack, with rejected options and what the M1 report already fixed (TV1, 10/11) | Source of truth for stack choices. Section 2.1 says edge applies snapshots by `version` only; `code/backend/README.md` (epoch + version) is newer |
| `DESIGN-SYSTEM.md` | UI design system (added in a parallel PR) | **Source of truth for UI** |
| `design-system.html` | Visual companion to `DESIGN-SYSTEM.md` | Reference |
| `tokens.css` | Shared CSS tokens, theme "Xưởng công nghiệp" (dark first, `data-theme="light"` variant), shadcn variable mapping, Tailwind v4 `@theme` block | Canonical token values. Copy into each app; do not fork values |
| `mockup-m2.html` | Mockup of the three devices (phone A, phone B kiosk, laptop) | Reference for the chosen look |
| `ui-options.html` | UI options that were considered | Historical; not the decision |
| `gates/gate-b.html`, `gates/README.md` | Chosen 3D glass-wing gate fragment (option B, 09/11) and its JS API | Copy into turnstile-mock static page |

## Rules

- Do not edit `DESIGN-SYSTEM.md`, `design-system.html` or `tokens.css` as a side effect of app work. Token or design changes go in their own PR.
- Apps copy `tokens.css` to `src/styles/tokens.css` and import it before Tailwind (instructions at the top of the file). There is no shared npm package.
- Hard rule from `tokens.css`: the QR area is always black on white (`--qr-fg` / `--qr-bg`), independent of theme.
- Gate page: one gate per page, all CSS under `.gb`, colours via `--gate-*` variables, respects `prefers-reduced-motion`.
- Stack changes: record them in `tech-stack.md` with the rejected alternative, and tell the team (CONTEXT.md lists settled choices).
- No build step; open the HTML files in a browser.

Related: T41 (#43), T44 (#46), T45 (#47).
