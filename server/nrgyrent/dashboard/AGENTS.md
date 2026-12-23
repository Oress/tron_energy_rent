# NRGYRent Ops Dashboard — Agent & Developer Guide

This folder (`server/nrgyrent/dashboard/`) contains the **Angular 20 standalone SPA** that replaces the legacy Metabase dashboard (`Основной дашборд`) and is served by Spring Boot under **`/dashboard`**.

---

## 1. Architecture & Packaging

- **Framework**: Angular 20 (Standalone Components, Angular Signals, `ChangeDetectionStrategy.OnPush`, native `@if`/`@for` control flow, lazy-loaded route chunks).
- **Base Href**: `/dashboard/` (`angular.json` builds directly into `dist/dashboard/` with hashed production bundles).
- **Spring Boot JAR Integration**:
  - `server/nrgyrent/pom.xml` uses `frontend-maven-plugin` + `maven-resources-plugin` to run `npm ci` + `npm run build` and copy `dashboard/dist/dashboard/*` into `target/classes/static/dashboard/` during `mvn package`.
  - Pass `-Dskip.frontend=true` to skip the frontend build during Java-only iterations.
  - `DashboardSpaController` redirects `/dashboard` → `/dashboard/` and forwards SPA deep links (`/dashboard/overview`, `/dashboard/orders`, `/dashboard/orders/inspect`, `/dashboard/cashflow`, `/dashboard/users`, `/dashboard/aml`, `/dashboard/login`) to `/dashboard/index.html` with `Cache-Control: no-cache, no-store, must-revalidate`.
- **Authentication & Safety**:
  - Protected strictly via HttpOnly `SameSite=Lax` cookie (`NRGYRENT_DASH_SESSION`) backed by `nrg_dashboard_sessions` in PostgreSQL.
  - Only active `UserRole.ADMIN` users can sign in (using Telegram `@username` or `telegram_id` + one-time password generated/reset in Telegram Bot → **Админка → 📊 Веб-дашборд**).
  - Read-only analytics endpoints live under `/api/dashboard/**`. Existing webhook callbacks (`/api/itrx/callback`, `/api/trxx/callback`) and `/actuator/**` are explicitly permitted without auth/CSRF interference.
- **Timezone & Locale**:
  - UI language is **Russian** (matching the Stitch reference and Metabase terminology).
  - Backend APIs store/return **UTC ISO-8601** timestamps and accept UTC `from`/`to` instants plus browser IANA `tz` for weekday/hourly demand aggregation.
  - Browser renders all timestamps in the admin's local timezone via `LocalDatePipe`.

---

## 2. NRGYRent Ops Design System

Derived from Stitch project **`MIGRATED COPY of NRGYRent Ops — Mobile Dashboard`** (`NRGYRent Ops` dark ops palette).

### Design Token Files (`src/styles/`)

| File | Responsibility |
| :--- | :--- |
| `src/styles/tokens.css` | All semantic CSS custom properties (`--nrg-*`). **Single source of truth.** |
| `src/styles/typography.css` | Semantic typography utility classes (`.nrg-headline-*`, `.nrg-title-md`, `.nrg-body-*`, `.nrg-label-*`, `.nrg-mono-*`). |
| `src/styles/base.css` | Dark canvas reset, Material Symbols config, `.nrg-input`, `.nrg-desktop-only` / `.nrg-mobile-only`, keyframes. |

### Color Tokens (Dark Obsidian-Navy Ops Palette)

| Role | Token | Value | Usage |
| :--- | :--- | :--- | :--- |
| Canvas | `--nrg-surface` | `#0f131c` | Page background |
| Recessed Input / Well | `--nrg-surface-lowest` | `#0a0e16` | Inputs, KPI inner wells, copy chips |
| Low Surface Card | `--nrg-surface-low` | `#181c24` | Primary cards, filter sheet, table wrapper |
| Container Surface | `--nrg-surface-container` | `#1c2028` | List cards, bottom nav, secondary buttons |
| Elevated / Hover | `--nrg-surface-high` | `#262a33` | Hover states, subtle pills |
| Highest / Bar Default | `--nrg-surface-highest` | `#31353e` | Neutral chart bars, toasts |
| Primary Accent | `--nrg-primary` / `--nrg-primary-container` | `#adc6ff` / `#4d8eff` | Active tabs, primary CTAs, links, peak bars |
| Profit / Healthy | `--nrg-tertiary` / `--nrg-tertiary-container` | `#4edea3` / `#00a572` | Positive P&L, `COMPLETED`, live indicators |
| Loss / Alert / Refund | `--nrg-secondary` / `--nrg-secondary-container` | `#ffb3ad` / `#b20119` | `REFUNDED`, low liquidity warning, withdrawals |
| Pending / In-Progress | `--nrg-warning` | `#fbbf24` | `PENDING`, in-flight swap statuses |
| Primary / Secondary Text | `--nrg-on-surface` / `--nrg-on-surface-variant` / `--nrg-outline` | `#dfe2ee` / `#c2c6d6` / `#8c909f` | Text hierarchy |
| Borders | `--nrg-border` / `--nrg-border-subtle` / `--nrg-border-strong` | `rgba(66,71,84, 0.55 / 0.32 / 0.85)` | 1px hairline separation |

### Typography & Numeric Formatting

- **Display / Headings / Card Titles**: `Manrope` (`--nrg-font-display`)
- **Body / Controls / Labels**: `Inter` (`--nrg-font-body`)
- **All Numerical Figures, TRX/USDT, IDs, Hashes, Addresses, Timestamps**: `JetBrains Mono` (`--nrg-font-mono`) with `font-variant-numeric: tabular-nums`.
- **Icons**: Material Symbols Outlined (`.material-symbols-outlined`, add `.filled` for active states).

### Spacing, Radii & Motion

- **Spacing Grid**: 4px/8px baseline (`--nrg-space-1` = `4px`, `2` = `8px`, `3` = `12px`, `4` = `16px`, `6` = `24px`, `8` = `32px`).
- **Radii**: `--nrg-radius-sm` (`6px`), `--nrg-radius-md` (`8px` buttons/chips/inputs), `--nrg-radius-lg` (`12px` cards/tables), `--nrg-radius-xl` (`16px` modal/sheet).
- **Motion**: `--nrg-motion-fast` (`150ms ease-out`), `--nrg-motion-standard` (`250ms ease-in-out`).

---

## 3. Custom Reusable Component Library (`src/app/ui/`)

**RULE FOR ALL AGENTS & DEVELOPERS**: Always compose pages using the custom `nrg-*` design system components exported from `src/app/ui` (`import { ... } from '../../ui'`). Do **not** introduce third-party UI kits (Material, PrimeNG, Bootstrap) or hardcode ad-hoc hex colors in feature templates/styles when a token or `nrg-*` component exists.

| Selector | Component | Purpose & Key Inputs/Outputs |
| :--- | :--- | :--- |
| `<nrg-card>` | `NrgCardComponent` | Standard surface container. Inputs: `surface` (`'low' \| 'container' \| 'lowest'`), `tone` (`'default' \| 'alert' \| 'success'`), `padding` (`'none' \| 'sm' \| 'md' \| 'lg'`), `interactive`. |
| `<nrg-badge>` | `NrgBadgeComponent` | Status/provider/type pill. Inputs: `tone` (`'neutral' \| 'primary' \| 'success' \| 'error' \| 'warning'`), `mono`. |
| `<nrg-button>` | `NrgButtonComponent` | Consistent interactive button. Inputs: `variant` (`'primary' \| 'secondary' \| 'ghost' \| 'icon'`), `size` (`'sm' \| 'md' \| 'lg'`), `loading`, `disabled`, `block`, `type`. Output: `clicked`. |
| `<nrg-kpi-tile>` | `NrgKpiTileComponent` | Metric tile with monospace tabular figure & status dot/badge. Inputs: `label`, `value`, `unit`, `sublabel`, `statusDot`, `badgeText`, `tone`, `valueTone`, `compact`. |
| `<nrg-segmented-tabs>` | `NrgSegmentedTabsComponent` | Sub-navigation tab bar with live counts. Inputs: `tabs` (`NrgTabItem[]`), `activeId`, `stretch`. Output: `activeChange`. |
| `<nrg-copy-chip>` | `NrgCopyChipComponent` | Truncated monospace address/hash chip with clipboard copy toast + optional external Tronscan link. Inputs: `value`, `head`, `tail`, `externalUrl`, `linkText`, `toastLabel`. |
| `<nrg-bar-chart>` | `NrgBarChartComponent` | Pure CSS/Signal dark-ops bar chart with peak highlighting, Y-axis or time markers, and interactive hover/focus readout. Inputs: `data` (`NrgBarDatum[]`), `height`, `showYAxis`, `showXLabels`, `axisMarkers`, `dense`. |
| `<nrg-data-table>` | `NrgDataTableComponent` | Desktop horizontal-scroll table wrapper styling `thead th`, `tbody td`, `.num`, and `tr.clickable`. Pair with `.nrg-mobile-only` cards + `.nrg-desktop-only` table for mobile-first responsiveness. |
| `<nrg-pagination>` | `NrgPaginationComponent` | Page controls + total count. Inputs: `page`, `totalPages`, `totalElements`. Output: `pageChange`. |
| `<nrg-empty-state>` | `NrgEmptyStateComponent` | Consistent empty-result placeholder. Inputs: `icon`, `title`, `description`. |
| `<nrg-skeleton>` | `NrgSkeletonComponent` | Animated dark shimmer placeholder. Inputs: `count`, `height`. |
| `<nrg-toast-host>` | `NrgToastHostComponent` | Global floating toast host powered by `ToastService`. |
| `<nrg-filter-sheet>` | `NrgFilterSheetComponent` | Global Filter & Quick Order Lookup sheet/modal connected to `FilterStateService`. |
| `<nrg-app-shell>` | `NrgAppShellComponent` | Responsive shell: sticky TopAppBar + desktop 5-tab nav + mobile filter strip + mobile bottom 5-tab nav. |

### Shared Core Pipes (`src/app/core/pipes/`)

- `trx` (`TrxPipe`): Converts SUN integer (`1 TRX = 1,000,000 SUN`) to comma-grouped 3-decimal TRX (`sun | trx: true` adds leading `+` for positive profit).
- `shortHash` (`ShortHashPipe`): Truncates TRON addresses / hashes (`value | shortHash: 4 : 4`).
- `localDate` (`LocalDatePipe`): Formats UTC ISO-8601 strings in the user's browser local timezone (`'full' | 'short' | 'date'`).
- `relativeTime` (`RelativeTimePipe`): Renders Russian relative age/recency (`12 мин. назад`, `14д 6ч`).

---

## 4. Guidelines for Extending the Dashboard

1. **Design Tokens Only**: Always use `var(--nrg-*)` in component styles; never introduce raw hex colors.
2. **Reuse `src/app/ui` Primitives**: If you need a new visual primitive used on 2+ screens, add it under `src/app/ui/<name>/`, export it from `src/app/ui/index.ts`, and document it in Section 3 above.
3. **Mobile-First Responsive**: Every data-heavy view must render clean stacked cards on `< 768px` (`.nrg-mobile-only`) and dense scannable `<nrg-data-table>` views on `>= 768px` (`.nrg-desktop-only`).
4. **Signals & OnPush**: Use `ChangeDetectionStrategy.OnPush`, `signal()`, `computed()`, `effect()`, and `input()`/`output()`. Keep `FilterStateService` as the single source of truth for global date/user/provider/balance filters and `SortStateService` for persisted per-view sortings (both backed by versioned `localStorage` via `BrowserStorageService`).
5. **Prefix**: All Angular selectors must use the `nrg-` prefix (configured in `angular.json`).

---

## 5. Commands

```bash
# Development server (proxies /api -> http://localhost:8080)
cd server/nrgyrent/dashboard
npm start

# Production build (outputs to dist/dashboard/ with baseHref=/dashboard/)
npm run build

# Headless unit tests
npm run test:ci

# Full Spring Boot JAR build including Angular SPA packaging
cd server/nrgyrent
mvn package
```
