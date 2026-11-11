# TMC Design System (M2 frontends)

This is the single source for UI work on the three M2 frontends. It codifies what was decided on 09/11/2026 (`tokens.css`, `mockup-m2.html`, `ui-options.html`). It does not redesign anything. If something here conflicts with the mockup, this file wins. The one exception is visual taste: the mockup is the reference for how things look.

| App | Device | Path |
|---|---|---|
| `code/kiosk` (PWA) | Phone B, scans QR | `https://<LAN-IP>:5174/?kioskId=BD-K01` |
| `code/web-portal` | Phone A, shows QR | `http://<LAN-IP>:5173` |
| `code/web-portal` route `/panel` | Laptop window 2, presenter only | `http://localhost:5173/panel` |
| `turnstile-mock` static page | Laptop window 1 / projector | `http://localhost:8081/simulator` |

Files:

- [`tokens.css`](tokens.css): every value. Copy it into each app; do not fork values.
- [`design-system.html`](design-system.html): living style guide. Open it locally. It links `tokens.css`, so it always shows the current values. It has a light/dark toggle (`?theme=light` works too).
- [`mockup-m2.html`](mockup-m2.html): clickable 3-device mockup. **It embeds a copy of `tokens.css` from 09/11 and does not have the 11/11 additions (§3.8).** Read token values from `tokens.css`, not from the mockup.
- [`gates/gate-b.html`](gates/gate-b.html) + [`gates/README.md`](gates/README.md): 3D glass-flap gate fragment.
- API contract for states: [`../api/openapi.yaml`](../api/openapi.yaml), [`../api/qr-format.md`](../api/qr-format.md), [`../api/turnstile-mock.yaml`](../api/turnstile-mock.yaml).

## 1. Principles

1. **Kiosk first.** The kiosk scan screen is the most important screen. People read it while walking, at about 1.5 m. It has one big message, one icon and one next step. Nothing else competes with it.
2. **Readable at arm's length.** Result text uses `--text-kiosk` (clamp 32 to 72 px), and body text is at least 16 px. Use the mono font for codes, IDs and timers, with tabular numbers.
3. **High contrast, dark first.** The default theme is dark. Every text pair is AA or better (§3.1). The QR is always black on white.
4. **Offline is a normal state, not an error.** "Granted offline", "syncing", "heartbeat lost" and "config too old" each have their own designed state, colour role and copy. Never show a generic "Lỗi mạng".
5. **Every denial says why and what to do next.** Never show a bare error code. The slug goes in a small chip for debugging, and the sentence goes in Vietnamese.
6. **Color is never the only signal.** Every status has an icon and a word.
7. **One accent.** Safety yellow is the only accent: primary buttons, focus, the countdown and hazard stripes. Status colours are only for status.

## 2. Hard rules (check in review)

| # | Rule | How |
|---|---|---|
| R1 | QR is `--qr-fg` on `--qr-bg` in every theme. Quiet zone ≥ 4 modules. Width ≥ 60% of viewport width; on phone A it fills the content width. No logo, no rounded modules, no colour. | `<QRCodeSVG value={code} level="M" marginSize={4} bgColor="#ffffff" fgColor="#111111" />` inside a `rounded-qr bg-qr-bg` box, `className="w-full h-auto"`. 114 chars → version 7 (45×45) at M. |
| R2 | Touch targets ≥ 48 × 48 px (`--touch-min`) with ≥ 8 px gap. Kiosk buttons are 64 px (`--touch-kiosk`). | shadcn `Button` default `h-12`; `Input` `h-12`; Switch gets a 48 px hit area (`before:` inset). The mockup used 44 px; build with 48. |
| R3 | Never rely on colour alone: every status = icon + text. | Badge, Alert, result card, table cells. |
| R4 | `prefers-reduced-motion: reduce` → all `--dur-*` become 1 ms (already in `tokens.css`). Scan line and spinner stop moving; gate flaps snap. | Only animate `transform` and `opacity`. Do not add JS timers for decoration. |
| R5 | Visible focus: `outline: var(--focus-width) solid var(--focus-ring); outline-offset: var(--focus-offset)`. Never `outline: none` without a replacement. | shadcn `focus-visible:ring-ring` is fine because `--ring` → `--focus-ring`. |
| R6 | The kiosk scan screen uses the fixed `--kiosk-*` palette. It does not follow `data-theme`. | Setup, camera permission and cert-help screens do follow the theme. |
| R7 | Branch on the problem `type` slug, never on `title` or HTTP status (two different 403s exist). | §7 table. |
| R8 | One primary button per screen. Destructive actions (Đăng xuất, Thu hồi) use the outline danger style and sit away from other actions. | |
| R9 | Live regions: the kiosk result card is `role="status" aria-live="polite"`; the blocking kiosk states and form errors are `role="alert"`. | Toasts (Sonner) never take focus. |
| R10 | Vietnamese UI copy comes from this file. Keep the diacritics. Do not invent error codes in the UI. | |

## 3. Tokens

All names are CSS custom properties in `tokens.css`. Use the Tailwind class in components (§4.2) and `var(--name)` in plain CSS.

### 3.1 Colour roles

Contrast is measured against `--bg` (dark / light).

| Role | Variable | Dark | Light | Tailwind | Use |
|---|---|---|---|---|---|
| Page background | `--bg` | `#15181b` | `#eceae5` | `bg-bg` / `bg-background` | page |
| Card, panel | `--surface` | `#1d2125` | `#f8f7f4` | `bg-surface` / `bg-card` | cards, popovers |
| Input, zebra | `--surface-2` | `#252a2f` | `#e2dfd8` | `bg-surface-2` / `bg-muted` / `bg-secondary` | inputs, rows |
| Hover, raised | `--surface-3` | `#2e343a` | `#d6d2ca` | `bg-surface-3` / `bg-accent` | hover, selected |
| Hairline | `--line` | `#353b42` | `#cfcac1` | `border-line` / `border-border` | dividers |
| Strong line | `--line-strong` | `#4a525a` | `#a9a397` | `border-line-strong` / `border-input` | input borders, switch off |
| Scrim | `--scrim` | 60% black | 45% black | — | dialog backdrop |
| Text | `--fg` | `#ebe9e4` 14.7:1 | `#1c1e20` 13.9:1 | `text-fg` / `text-foreground` | body |
| Secondary text | `--muted` | `#a3a9af` 7.5:1 | `#4f5458` 6.4:1 | `text-muted-foreground` | help, captions |
| Small labels | `--subtle` | `#7f868d` 4.8:1 | `#62676c` 4.8:1 | `text-subtle` | ≥ 14 px only |
| Accent fill | `--accent` | `#f2c200` | `#f2c200` | `bg-primary` | primary button, countdown, scan line |
| On accent | `--on-accent` | `#16181a` 10.6:1 | same | `text-primary-foreground` | text on yellow |
| Accent text | `--accent-ink` | `#f2c200` | `#7a5f00` 5.0:1 | `text-accent-ink` | links, code, active nav |
| Accent tint | `--accent-soft` | 14% | 22% | `bg-accent-soft` | selection tint |
| Focus | `--focus-ring` | = accent | = accent-ink | `ring-ring` / `outline-ring` | focus outline **(new)** |
| Success | `--ok` / `--on-ok` / `--ok-soft` | `#3ccf6b` 8.8:1 | `#157a3b` 4.5:1 | `text-ok bg-ok-soft` | granted, synced |
| Danger | `--bad` / `--on-bad` / `--bad-soft` | `#ff6b6f` 6.4:1 | `#b8262b` 5.2:1 | `text-bad bg-bad-soft` / `destructive` | denied, destructive |
| Warning | `--warn` / `--on-warn` / `--warn-soft` | `#f5a524` 8.7:1 | `#8f5300` 5.1:1 | `text-warn bg-warn-soft` | offline, pending, ≤ 5 s |
| Info | `--info` / `--on-info` / `--info-soft` | `#7cb7ff` 8.5:1 | `#1d5fb8` 5.2:1 | `text-info bg-info-soft` | verifying, syncing |
| QR | `--qr-fg` / `--qr-bg` | `#111111` / `#ffffff` 18.9:1 | same | `text-qr-fg bg-qr-bg` | QR only |
| Gate page | `--gate-bg --gate-fg --gate-steel --gate-accent --gate-ok --gate-bad --gate-warn` | see file | `--gate-bg/-fg` change | — | `gate-b.html` reads these |
| Hazard stripe | `--hazard` | yellow/black 45° | same | `bg-(image:--hazard)` | brand mark, blocking kiosk states |

Kiosk scan screen, fixed, **new**. These are the mockup's hard-coded colours, now named:

| Variable | Value | Pair / contrast | Use |
|---|---|---|---|
| `--kiosk-bg` / `--kiosk-fg` / `--kiosk-sub` / `--kiosk-line` | `#0f1113` / `#ebe9e4` / `#cfd2d5` / `#2a2f34` | 15:1 | screen, top bar |
| `--kiosk-panel` | `#1a1d21` | fg 13.9:1 | result half when idle |
| `--kiosk-ok` / `--kiosk-on-ok` | `#1f8f45` / `#06140a` | 4.6:1 | granted (heading **and** sub use `on-ok`; the mockup's `#0b2413` sub was 4.0:1) |
| `--kiosk-bad` / `--kiosk-on-bad` / `--kiosk-bad-glyph` | `#5c1517` / `#ebe9e4` / `#ff6b6f` | 11:1 | denied |
| `--kiosk-warn` / `--kiosk-on-warn` | `#c98612` / `#1d1302` | 6.0:1 | granted offline |
| `--kiosk-info` / `--kiosk-on-info` | `#173a63` / `#ebe9e4` | 9.5:1 | verifying, syncing |
| `--kiosk-badge-ok/-warn/-bad` | `#5fe08a` / `#f7b84a` / `#ff8a8d` | ≥ 8:1 on kiosk-bg | top-bar pills |
| `--kiosk-viewfinder` | `#f4f4f2` | | viewfinder corners |

### 3.2 Typography

Fonts: `--font-display` Be Vietnam Pro (600 to 800, headings and kiosk heading), `--font-sans` Fira Sans (400 to 700, body), `--font-mono` JetBrains Mono (IDs, eventId, keyVersion, timers). All three cover Vietnamese; load them with `&subset=vietnamese` and `display=swap`, or self-host them in the PWA so the kiosk works offline.

| Token | Size | Weight / font | Use |
|---|---|---|---|
| `--text-kiosk` | clamp(32px, 7vmin, 72px) | 800 display, `--leading-tight` | kiosk result heading |
| `--text-kiosk-sub` | clamp(18px, 3.4vmin, 32px) | 400 sans | kiosk explanation |
| `--text-3xl` | 36 | 800 display | page title (style guide, panel) |
| `--text-2xl` | 28 | 800 display | section title, big numbers (outbox count, mono) |
| `--text-xl` | 22 | 800 display | screen title on phone |
| `--text-lg` | 18 | 700 display | card title |
| `--text-base` | 16 | 400 sans, `--leading-body` 1.55 | body, every `<input>` (stops iOS zoom) |
| `--text-sm` | 14 | 600 sans | labels, buttons, tables |
| `--text-xs` | 12 | 600 sans | badges, captions; never paragraphs |

Inside the fixed 300 px phone frames of the mockup, kiosk text uses `cqi` units. In the real full-screen app, use `--text-kiosk` / `--text-kiosk-sub`.

### 3.3 Spacing

4 px rhythm: `--space-1` 4, `-2` 8, `-3` 12, `-4` 16, `-5` 20, `-6` 24, `-8` 32, `-10` 40, `-12` 48, `-16` 64. Tailwind v4's default `--spacing: 0.25rem` gives the same numbers (`p-4` = 16 px = `--space-4`), so use normal Tailwind spacing classes. Phone gutters are 16 px. Gaps between touch targets are at least 8 px.

### 3.4 Radius

| Token | px | Tailwind (after §4.2) | Use |
|---|---|---|---|
| `--radius-sm` | 6 | `rounded-sm`, `rounded-md` | buttons, inputs, alerts, chips |
| `--radius-md` | 10 | `rounded-lg`, `rounded-xl` | cards, panels, dialogs, banner |
| `--radius-qr` | 14 | `rounded-qr` | white box around the QR **(new)** |
| `--radius-device` | 28 | `rounded-device` | device frames (mockups only) |
| `--radius-pill` | 999 | `rounded-full` | badges, status pills |

### 3.5 Shadow

`--shadow-1` (`shadow-card`) is for resting cards. `--shadow-2` (`shadow-raised`) is for dialogs, popovers and device frames. Both are tinted per theme. Do not use other shadows.

### 3.6 Motion

| Token | Value | Use |
|---|---|---|
| `--dur-fast` | 120 ms | button press, hover |
| `--dur-base` | 200 ms | state colour change, switch |
| `--dur-slow` | 320 ms | kiosk result panel enters (translateY 12 px + fade) |
| `--dur-gate` | 550 ms | gate flaps open |
| `--ease-out` | cubic-bezier(.22, 1, .36, 1) | entering, opening |
| `--ease-in` | cubic-bezier(.55, 0, 1, .45) | leaving |
| countdown | 250 ms linear | ring `stroke-dashoffset` tick (the only linear motion) |

All four `--dur-*` become 1 ms under reduced motion. The scan line and spinner animations are also wrapped in `@media (prefers-reduced-motion: no-preference)`. Animation must never delay the gate command: the kiosk calls `POST /gates/{gateId}/open` first and animates afterwards.

### 3.7 Z-index

`--z-base` 0, `--z-sticky` 20 (top bars, bottom nav), `--z-overlay` 30 (QR stale overlay, scrim), `--z-dialog` 40, `--z-toast` 50. In Tailwind write `z-(--z-dialog)`. Do not use other z values.

### 3.8 Added on 11/11/2026

No existing variable was renamed. Additions in `tokens.css`:

- `--focus-ring` (dark = accent, light = `--accent-ink`), `--focus-width` 3px, `--focus-offset` 2px. `--ring` now points to `--focus-ring`. The reason: yellow `#f2c200` on the light background is 1.4:1, below the 3:1 a focus indicator needs.
- `--touch-min` 48px, `--touch-kiosk` 64px.
- `--icon-sm` 16, `--icon-md` 20, `--icon-lg` 28 (Tabler outline icons, stroke 1.75; kiosk result glyph stroke 2.4).
- `--radius-qr` 14px.
- The whole `--kiosk-*` block (§3.1).
- The commented `@theme` block was rewritten (§4.2).

`mockup-m2.html` still embeds the 09/11 copy (it says "copied verbatim"). That copy is now older. Do not edit the mockup to match; read values from `tokens.css`.

## 4. Install in an app

### 4.1 Files and import order

1. Copy `docs/design/tokens.css` to `src/styles/tokens.css` in `code/kiosk` and `code/web-portal`, and to `src/main/resources/static/tokens.css` in `turnstile-mock`. Copy it again whenever it changes. Do not edit the copies.
2. In `src/index.css`:

```css
@import "./styles/tokens.css";
@import "tailwindcss";
@import "tw-animate-css";          /* added by shadcn init; keep */

/* paste the commented @custom-variant + @theme inline block from the end of tokens.css here */

@layer base {
  * { @apply border-border; }
  body { @apply bg-background text-foreground font-sans; }
  :focus-visible { outline: var(--focus-width) solid var(--focus-ring); outline-offset: var(--focus-offset); }
}
```

`tokens.css` is unlayered, so its values beat Tailwind's default theme variables with the same name (`--text-*`, `--radius-sm`, `--ease-out`, `--font-*`). This is on purpose.

3. Theme: `<html lang="vi">` is dark by default. web-portal may set `data-theme="light"` (for example in a sunny lobby). The kiosk scan screen ignores the theme (R6).
4. Fonts: web-portal can use the Google Fonts `<link>` from the mockup. The kiosk must self-host the fonts (for example with `@fontsource/be-vietnam-pro`, `@fontsource/fira-sans`, `@fontsource/jetbrains-mono` and the Vietnamese subset) so the PWA cache works without the Internet. The fallback is `system-ui`.

### 4.2 Tailwind ↔ shadcn name collision (read this)

`tokens.css` uses `--accent` (yellow) and `--muted` (secondary text colour). shadcn components use the classes `bg-accent` (hover background) and `bg-muted` (subtle background). The `@theme` block therefore maps the Tailwind names to shadcn meanings:

| Tailwind class | Resolves to | So for the TMC meaning use |
|---|---|---|
| `bg-accent`, `text-accent-foreground` | `--surface-3`, `--fg` | yellow: `bg-primary`, `text-primary-foreground`, `text-accent-ink`, `bg-accent-soft` |
| `bg-muted`, `text-muted-foreground` | `--surface-2`, `--muted` | secondary text: `text-muted-foreground` |
| `ring-ring` | `--focus-ring` | |
| `dark:` variant | `html:not([data-theme="light"])` | shadcn `dark:` styles apply in our default theme |

CSS variable names did not change. Plain CSS (the gate page) still uses `var(--accent)`.

### 4.3 shadcn `components.json`

```json
{
  "$schema": "https://ui.shadcn.com/schema.json",
  "style": "new-york",
  "rsc": false,
  "tsx": true,
  "tailwind": { "config": "", "css": "src/index.css", "baseColor": "neutral", "cssVariables": true, "prefix": "" },
  "aliases": { "components": "@/components", "utils": "@/lib/utils", "ui": "@/components/ui", "lib": "@/lib", "hooks": "@/hooks" },
  "iconLibrary": "lucide"
}
```

After `npx shadcn@latest init`, **delete the `:root { ... }`, `.dark { ... }` and `@theme inline { ... }` blocks that init writes into `index.css`**, and use the block from `tokens.css` instead. Otherwise shadcn's oklch defaults override the theme.

Icons: the mockup uses Tabler outline. `lucide-react` is what shadcn expects and looks the same at 1.75 stroke. Use lucide in React (`ScanLine`, `ShieldCheck`, `Check`, `Clock`, `Repeat`, `Ban`, `KeyRound`, `Lock`, `TriangleAlert`, `X`, `ServerOff`, `WifiOff`, `Wifi`, `CloudUpload`, `RefreshCw`, `Camera`, `DoorOpen`, `LogOut`, `Eye`, `Sun`, `QrCode`, `History`, `User`). Use one family per app.

### 4.4 Components to add, and edits after adding

| App | `npx shadcn@latest add …` |
|---|---|
| web-portal | `button input label form alert badge card tabs sonner` + for `/panel`: `switch slider dialog table` |
| kiosk | `button input label select alert badge card tabs dialog` |
| turnstile-mock | none (static HTML + `tokens.css` + `gate-b.html`) |

Edits after adding (keep them small and note them in the file header):

- `button.tsx`: default size `h-12 px-4` (R2); add `size: "kiosk"` = `h-16 px-6 text-lg`; change `destructive` to `border border-bad/50 bg-transparent text-bad hover:bg-bad-soft` (shadcn's `text-white` on `--bad` is 2.6:1 and does not match the mockup).
- `input.tsx`: `h-12 text-base` (16 px, avoids iOS zoom).
- `badge.tsx`: `rounded-full h-[26px]`; add variants `ok | warn | bad | info` = `text-ok bg-ok-soft border-transparent` (and so on).
- `alert.tsx`: add variants `warn | info | bad` = `bg-warn-soft border-warn/45 [&>svg]:text-warn` (and so on).
- `switch.tsx`: checked = `data-[state=checked]:bg-ok`; unchecked = `bg-line-strong`; add `relative before:absolute before:-inset-y-2.5 before:inset-x-0` for the 48 px hit area.

## 5. Shared primitives

| Name | Built from | Notes |
|---|---|---|
| Button | shadcn Button | primary (yellow), secondary (`surface-2` + `line-strong`), ghost, danger (outline red). Loading: spinner + "Đang …" + `aria-disabled`. Disabled: 45% opacity. |
| StatusBadge | shadcn Badge | pill, icon + word, tone `ok/warn/bad/info/neutral`. |
| Alert | shadcn Alert | icon + bold cause + next step. `role="status"` (warn, info) or `role="alert"` (bad). |
| Field | Label + Input + help/error | Label above the input; help or error directly below it; error = `aria-invalid` + `aria-describedby`; after a failed submit, focus the first invalid field. |
| Toast | Sonner | Short success messages only; 4 s; never takes focus. |

## 6. Component inventory and copy

Copy is the exact Vietnamese string. `{…}` is a variable. IDs follow the API (`BD-K01`, `BD-G01`, `NV100042`, eventId = UUID).

### 6.1 Kiosk PWA

Layout: top bar, then the split area. Portrait = camera on top (38 to 42%), result below. Landscape = camera left (44%), result right. It is the same component with the grid direction swapped. Keep the screen awake with Wake Lock. The rear camera is the default (`?cam=front` switches it). Use `<video playsinline muted autoplay>`.

**Top bar** (`KioskTopBar`, always visible, `--kiosk-*` palette)

| Part | State | Copy | Style |
|---|---|---|---|
| Station | — | `{kioskId}` (e.g. `BD-K01`) | 700, 12 to 14 px |
| ConnectionBadge | online | `Trực tuyến` + wifi | `kb ok` |
| | backend unreachable (last claim timed out / 502–504) | `Mất máy chủ` + server-off | `kb warn` |
| | `navigator.onLine === false` or LAN lost | `Mất Wi-Fi` + wifi-off | `kb bad` |
| OutboxBadge | n > 0 | `{n} chờ gửi` + cloud-upload | `kb warn`; hidden when n = 0 |
| Clock | — | `HH:mm:ss` | mono 700 |

**Camera frame** (`ScanViewfinder`)

| State | Visual | Copy |
|---|---|---|
| idle | 4 white corners, yellow scan line moving (static under reduced motion), tag top left | `Camera sau` / `Camera trước` |
| captured | Last decoded frame frozen inside the corners until the result clears | — |
| permission denied | Corners at 25% opacity | `Chưa có quyền camera` + button `Cho phép camera` (setup screen) |
| stopped | Corners at 25% opacity, no video | `Camera đã tắt` (only when the kiosk is revoked) |

**Scan result card** (`ResultPanel`, `role="status" aria-live="polite"`)

Structure, top to bottom: round glyph (44 px), heading (`--text-kiosk`, display 800), optional name (700), sub sentence (`--text-kiosk-sub`), optional progress bar, optional mono chips (slug or detail, for debugging). It slides in over `--dur-slow`. A result holds for about 3 s (granted) or 5 s (denied), then returns to idle. A new scan replaces it immediately. Put these hold times in config constants, not tokens.

| State | When | Tone | Glyph | Heading | Sub (next step) | Chips |
|---|---|---|---|---|---|---|
| idle | waiting | panel | scan | `Đưa mã QR vào khung` | `Mở web TMC trên điện thoại, giữ màn hình cách camera khoảng 20 cm.` | — |
| verifying | steps 1–5 local + claim in flight (≤ 800 ms) | info | shield-check | `Đang xác minh` | checklist: `Giải mã QR` · `Chữ ký Ed25519, khóa v{kv}` · `Thời gian trong ±1 chu kỳ` · `Chưa dùng ở trạm nào` | — |
| granted | claim 201 | ok | check | `Mời qua cổng` | name, then `{employeeCode} · Vào ca {HH:mm:ss}` (`Ra ca` for OUT) | `Cổng {gateId} đã mở` / `Đang mở cổng {gateId}`, `Đã gửi máy chủ` / `Trong outbox` |
| granted-offline (server) | claim timeout 800 ms, no response, 502/503/504 | warn | server-off | `Mời qua cổng` | name, then `Máy chủ chưa phản hồi. Sự kiện đã lưu vào outbox, sẽ gửi khi máy chủ lên lại.` | `Outbox: {n} chờ gửi` |
| granted-offline (Wi-Fi) | browser offline | warn | wifi-off | `Mời qua cổng` | name, then `Kiosk mất Wi-Fi. Sự kiện đã lưu trong máy, sẽ gửi khi có mạng lại.` | `Outbox: {n} chờ gửi` |
| syncing | outbox flushing after reconnect | info | cloud-upload | `Đang đồng bộ` | `Gửi {total} sự kiện từ outbox lên máy chủ. Vẫn quét bình thường trong lúc gửi.` + progress bar | `{done}/{total} đã xác nhận` |
| denied | see §7 | bad | per slug | per slug | per slug | slug |
| kiosk revoked | 403 `kiosk-revoked` | blocking bad | ban | `Kiosk đã bị thu hồi` | `Trạm này không còn được phép quét. Liên hệ quản trị để cấp lại thiết bị.` | `{kioskId}` |
| config too old | last successful refresh of keys + revocations is older than `maxConfigAge` (24 h) | blocking bad | refresh | `Cần kết nối để cập nhật` | `Khóa và danh sách thu hồi đã cũ hơn 24 giờ. Kiosk tạm ngừng cho qua cho tới khi kết nối lại máy chủ.` | `Cập nhật lần cuối {dd/MM HH:mm}` |

A blocking state replaces the whole split area with one `--kiosk-bad` panel and a faint hazard-stripe overlay, `role="alert"`. Kiosk revoked stops the camera. Config too old keeps the camera on, and every scan shows the same panel. It clears as soon as a refresh succeeds.

**First-run screens** (these follow the theme; copy is in the mockup): `SetupWizard` (`Thiết lập trạm`, fields `Mã trạm (kioskId)`, `Cổng`, camera choice, button `Lưu và bắt đầu`), camera permission (`Cho phép dùng camera`, button `Cho phép camera`), `CertHelp` (`Chứng chỉ chưa được tin cậy.`, with Android / iPhone tabs and the button `Tôi đã cài, thử lại`).

### 6.2 Web-portal (phone A)

**LoginForm** (shadcn Form)

| State | Copy / behaviour |
|---|---|
| default | Title `TMC Chấm công`, lede `Đăng nhập để lấy mã QR vào cổng.`, fields `Mã nhân viên` (`autocomplete="username"`) and `Mật khẩu` (`autocomplete="current-password"`, show/hide button `Hiện mật khẩu` / `Ẩn mật khẩu`), help `Quên mật khẩu: liên hệ phòng Nhân sự.`, primary `Đăng nhập` |
| loading | button `Đang đăng nhập…`, spinner, `aria-disabled` |
| `validation-failed` | under the empty field: `Nhập mã nhân viên.` / `Nhập mật khẩu.` |
| `unauthenticated` | under the password: `Sai mã nhân viên hoặc mật khẩu.` (one message for both cases; the mockup's attempt counter is not in the API, so leave it out) |
| `employee-revoked` | Alert bad: `Tài khoản đã bị khóa. Liên hệ phòng Nhân sự.` |
| `forbidden` (CSRF) | `Phiên làm việc đã hết hạn. Tải lại trang rồi đăng nhập lại.` (re-read the `XSRF-TOKEN` cookie and retry once before showing it) |

**QRDisplay + CountdownRing** (full screen, `GET /api/qr/current`)

Layout, top to bottom: name and employee code (small, muted), the QR box (R1), a meta row with the ring and text, a hint, then the bottom nav (`Mã QR` · `Lịch sử` · `Tài khoản`, icon + label, active = `text-accent-ink`).

| State | Ring | Meta text | Other |
|---|---|---|---|
| counting | `--accent` arc, `{s}` in mono | `Mã đổi sau {s} giây` + mono `keyVersion {kv} · nonce {nonce}` | hint `Tăng độ sáng màn hình để camera đọc nhanh hơn.` |
| ≤ 5 s | arc turns `--warn` | same | — |
| fetching next | `--line-strong`, `…` | `Đang lấy mã mới` / `Giữ nguyên màn hình, mã đổi sau giây lát.` | keep the old QR until the new one arrives; no blank frame |
| offline (fetch failed after `expiresAt`) | replaced by button `Thử lại` | — | Alert warn on top: `Mất kết nối. Không lấy được mã mới. Bật lại Wi-Fi hoặc 4G rồi bấm Thử lại.`; white 88% overlay on the QR: `Mã đã hết hạn` / `Kiosk sẽ từ chối mã này` (M2 does not prefetch codes) |
| `unauthenticated` | — | — | go to login with info `Phiên đã hết hạn, đăng nhập lại.` |
| `employee-revoked` | — | — | no QR; Alert bad `Tài khoản đã bị khóa. Không thể tạo mã QR. Liên hệ phòng Nhân sự.` + danger `Đăng xuất` |

Countdown follows server time: `remaining = expiresAt − (Date.now() + (serverTime − receivedAt))`. Refetch at `expiresAt`. Announce the countdown to screen readers only every 10 s (`aria-live="off"` on the number, plus a polite region for "Mã mới").

**History / Account**: copy as in the mockup. Badges are `đã ghi nhận` (ok) and `chờ đồng bộ` (warn). `Đăng xuất` is a full-width danger button, set apart from the other items.

### 6.3 `/panel` (laptop, presenter)

| Card | Component | States and copy |
|---|---|---|
| Máy chủ backend | Switch + code | running: `Đang chạy`, code `docker compose stop backend`; stopped: `Đã dừng`, code `docker compose start backend`; help `Tắt thật bằng lệnh này khi demo. Công tắc ở đây chỉ để tập.` |
| turnstile-mock | 2 Sliders | `Độ trễ mở cổng` 0–3000 ms (API allows up to 10000), value in mono `{n} ms`; `Tỉ lệ lỗi` 0–50% (API `failureRate` 0–1). Send `PUT /gates/config` on release, not on every move. |
| Khóa ký Ed25519 | KV + danger Button + Dialog | `Khóa đang dùng` / `keyVersion {n}`; button `Thu hồi keyVersion {n}`; dialog `Thu hồi keyVersion {n}?` / `Mã đã ký bằng khóa này sẽ bị kiosk từ chối ngay. Điện thoại nhân viên tự lấy mã mới ký bằng khóa v{n+1}.` / `Hủy` (ghost) + `Thu hồi` (danger) |
| Thử tấn công | Button | `Phát lại mã cũ` / help `Đưa ảnh chụp màn hình QR của lượt trước vào K1.` |
| Outbox từng kiosk | 2 big mono numbers | `{n}` + `{kioskId} chờ gửi`; ack line `Lô {HH:mm:ss}: {a}/{n} đã ack`; empty `Chưa có lô nào được gửi`; heartbeat older than 3 intervals (heartbeat every 5 s) → number `?` in warn + `{kioskId} mất heartbeat, số outbox chưa rõ` |
| EventTable | Table | columns `Giờ · eventId · Kiosk · Nhân viên · Kết quả · Đã đồng bộ`; newest 8 rows; result badge `Vào ca` (ok) / `Vào ca, offline` (warn) / `Từ chối: {reason}` (bad); synced `đã ack` (ok) / `chờ gửi` (warn) / `không cần` (muted); empty `Chưa có sự kiện. Chạy kịch bản 1 để bắt đầu.` |

### 6.4 Gate page (turnstile-mock `/simulator`)

Static HTML with `tokens.css` and `gates/gate-b.html`. It is driven by SSE `GET /gates/stream` (fallback: polling `GET /gates/{gateId}/status`).

| State | Trigger | Gate API | Gate status line | Banner (kick / name / detail) | Tone |
|---|---|---|---|---|---|
| idle | start, after reset | `GateDemoB.reset()` | `Sẵn sàng quét` | `Làn K1: chờ quét` / `Chưa có lượt quét` | neutral |
| open | `gate-opened`, kiosk online | `GateDemoB.open()` | `Hợp lệ: cổng mở` | `Làn K1: mời qua` / `{tên}` / `{mã NV}, {tổ}. Vào ca lúc {HH:mm:ss}.` | ok |
| offline open | `gate-opened` while last heartbeat `online:false` | `GateDemoB.offline()` | `Offline: đã ghi outbox, mở cổng` | `Làn K1: mời qua, đang offline` / … `Sự kiện nằm trong outbox của kiosk.` | warn |
| rejected | `gate-rejected` | `GateDemoB.reject(REASON[slug])` | `Từ chối: {reason}` | `Làn K1: từ chối` / `{tên}` / `Lý do: {reason}. Cổng giữ nguyên, sự kiện từ chối ghi vào audit log.` | bad |
| signal lost | no heartbeat for 3 intervals | none | unchanged | `Làn K1: mất tín hiệu` / `Mất heartbeat từ K1` / `Bảng điều khiển không còn thấy số outbox của K1. Cổng mô phỏng chờ lệnh.` | warn |
| SSE badge | EventSource open / error | — | — | `SSE đã kết nối` (ok, wifi) / `Mất SSE, đang polling` (warn, wifi-off) | |

Lane K2 is shown as a 2D row (`LaneStatus`), so the page has only one 3D gate. For a rejected scan, show the name only when the slug comes after the signature check (step 3 or later). Before that, `employeeId` is not verified, so show `Mã không xác định`.

## 7. Problem slug → kiosk message

The kiosk reads the slug from local verification (steps 1–5 in `qr-format.md`) or from the `type` of the claim response. The **gate reason** is the short lower-case text passed to `GateDemoB.reject()` and shown in the panel table (extends the `REASON` map in `gates/README.md`).

| Slug / cause | HTTP | Kiosk heading | Tone (role) | Icon (lucide / tabler) | Gate reason | Keeps scanning |
|---|---|---|---|---|---|---|
| offline (timeout 800 ms, no response, 502/503/504) | — | `Mời qua cổng` | warn | `ServerOff` / server-off (`WifiOff` if the browser is offline) | — (`GateDemoB.offline()`) | yes |
| `qr-malformed` | 400 / local 1 | `Không đọc được mã` | bad | `TriangleAlert` / alert-triangle | `mã không đọc được` | yes |
| `key-unknown` (key revoked) | 400 / local 2 | `Khóa đã bị thu hồi` | bad | `KeyRound` / key | `khóa không hợp lệ` | yes |
| `key-unknown` (unknown or outside window) | 400 / local 2 | `Khóa ký không nhận ra` | bad | `KeyRound` / key | `khóa không hợp lệ` | yes |
| `signature-invalid` | 400 / local 3 | `Mã không hợp lệ` | bad | `X` / x | `mã không hợp lệ` | yes |
| `qr-expired` | 400 / local 4 | `Mã đã hết hạn` | bad | `Clock` / clock | `mã hết hạn` | yes |
| `employee-revoked` | 403 / local 5 | `Nhân viên đã bị khóa` | bad | `Lock` / lock | `nhân viên bị khóa` | **yes** |
| `code-already-used` (local nonce cache, this kiosk) | local | `Mã đã dùng` | bad | `Repeat` / repeat | `mã đã dùng` | yes |
| `code-already-used` (edge 409, other kiosk / passback) | 409 | `Mã đã dùng ở trạm khác` | bad | `Ban` / ban | `mã đã dùng` | yes |
| `kiosk-unauthenticated` | 401 | `Trạm chưa được xác thực` | bad | `KeyRound` / key | `trạm chưa xác thực` | yes |
| `validation-failed` | 400 | `Không xử lý được lượt quét` | bad | `TriangleAlert` / alert-triangle | `dữ liệu sai` | yes |
| `server-error` (kiosk-local: 500 and any other status) | 500, other | `Máy chủ báo lỗi` | bad | `TriangleAlert` / alert-triangle | `lỗi máy chủ` | yes |
| `kiosk-revoked` | 403 | `Kiosk đã bị thu hồi` | bad, blocking | `Ban` / ban | `kiosk bị thu hồi` | **no**, camera off |
| `config-stale` (kiosk-local: config older than `maxConfigAge`) | — | `Cần kết nối để cập nhật` | bad, blocking | `RefreshCw` / refresh | `cần cập nhật cấu hình` | blocked until refresh |

Sub sentences (the next step) for each row are in §6.1 and in the style guide. Slugs that never reach the kiosk screen: `batch-too-large` (sync splits the batch and retries; log only), `unauthenticated` and `forbidden` (web-portal, §6.2). `server-error` and `config-stale` are kiosk-local reason codes, not API slugs. Keep them in the shared `qr-types.ts`, separate from `ProblemSlug`.

## 8. Accessibility and UX checklist (pre-merge)

Checked against the ui-ux-pro-max rules (accessibility, touch, layout, forms, motion):

- [ ] Every text pair is in §3.1 (AA). No new grey-on-grey.
- [ ] Focus is visible on every control, in both themes (R5).
- [ ] Targets ≥ 48 px, gaps ≥ 8 px (R2). The kiosk has no tiny controls on the scan screen.
- [ ] Status = icon + text (R3). Badges in tables too.
- [ ] Reduced motion tested (R4). No layout shift from animation.
- [ ] Inputs: visible label, 16 px text, `autocomplete`, error below the field, `aria-invalid`.
- [ ] Icon-only buttons have `aria-label` (`Hiện mật khẩu`, theme toggle).
- [ ] Phones: `min-h-dvh`, safe-area padding on the bottom nav (`pb-[env(safe-area-inset-bottom)]`), no horizontal scroll at 360 px, landscape kiosk layout works.
- [ ] Live regions as in R9. Errors move focus; toasts do not.
- [ ] `<html lang="vi">`.
- [ ] QR passes R1 at the device's real width, at the lowest and highest screen brightness.
