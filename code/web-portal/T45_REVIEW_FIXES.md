
# T45 Web Portal review fixes

This bundle contains the complete `code/web-portal/` source tree and the new
`.github/workflows/web-portal-ci.yml` workflow.

It intentionally excludes:
- `code/web-portal/.env.local` (local environment file; never share or commit)
- `node_modules/`
- `dist/`

After extracting at the repository root, remove these unused Vite template assets
if they still exist in your working tree:
- `code/web-portal/src/assets/hero.png`
- `code/web-portal/src/assets/react.svg`
- `code/web-portal/src/assets/vite.svg`
- `code/web-portal/public/icons.svg`

The current demo presenter controls remain at the turnstile mock `/?panel=1`.
This bundle does not implement the separate `/panel` presenter page.
