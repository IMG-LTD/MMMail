---
status: approved-design
spec_version: frontend-admin-ux-baseline-v0.1
spec_owner: main
target_release: v2.3.x frontend-admin hardening
review_history:
  - pass-0 created after user approval of Scheme A (2026-05-28)
authoritative_sources:
  - AGENTS.md
  - docs/frontend/v22-frontend-topology-audit.md
  - frontend-admin/src/components/feedback/PageStateWrapper.vue
  - frontend-admin/src/layouts/modules/global-content/index.vue
  - frontend-admin/src/views/home/index.vue
  - frontend-admin/src/views/search/index.vue
  - frontend-admin/src/views/contacts/index.vue
  - frontend-admin/src/views/meet/index.vue
  - frontend-admin/src/views/wallet/index.vue
  - ui-ux-pro-max guidance for admin dashboards, accessibility, loading states, navigation, and Vue semantics
---

# Frontend Admin UX Baseline Design

## 1. Goal

Improve `frontend-admin` as the only current product frontend by
closing high-confidence UX and accessibility baseline gaps found in
the current worktree. The work focuses on operational admin-dashboard
quality: predictable page structure, explicit loading/error/empty
states, keyboard and screen-reader landmarks, localized visible copy,
and stable verification.

This is not a visual rebrand. MMMail remains a quiet, dense,
self-hosted collaboration suite UI built on Vue, Vite, Naive UI,
UnoCSS, and the existing Soybean Admin-derived shell.

## 2. Product And Design Principles

The approved direction is Scheme A: baseline UX hardening.

Use the existing visual system and keep the interface work-focused.
`ui-ux-pro-max` guidance is applied as follows:

| Priority | Applied rule | MMMail interpretation |
|---|---|---|
| Accessibility | keyboard navigation, skip links, heading hierarchy, aria labels | Add a reliable main landmark and page semantics without redesigning the shell |
| Touch and interaction | loading feedback, tap/click feedback | Keep async actions visibly busy and retryable |
| Layout and responsive | no horizontal scroll, content priority | Preserve current responsive grids while improving semantic structure |
| Typography and color | semantic tokens, readable hierarchy | Avoid raw visual restyling; use existing tokens and i18n text |
| Navigation | active location and deep linking | Preserve current menu/router behavior; improve search query state where it already exists |

## 3. In Scope

### 3.1 Shell Semantics

Update `frontend-admin/src/layouts/modules/global-content/index.vue` so
route content is rendered inside a stable `<main>` landmark.

Required behavior:

- The main landmark has a stable id, for example `main-content`.
- It is keyboard focusable with `tabindex="-1"`.
- It keeps the existing route transition, keep-alive, reload, padding,
  scroll reset, and `bg-layout` behavior.
- It must not create nested scroll regions or reintroduce horizontal
  overflow.

### 3.2 Workspace Home Five-State Behavior

Update `frontend-admin/src/views/home/index.vue` to use the existing
`PageStateWrapper` pattern for the primary workspace load.

Required behavior:

- `loadWorkspace()` tracks `loading`, `error`, and `empty` explicitly.
- Any failed workspace request surfaces a visible retryable error state.
- Successful responses continue rendering product cards, system status,
  tasks, and activity.
- Empty workspace responses use an explicit empty state instead of a
  blank grid.
- Task toggle failures surface a visible error message; successful
  toggles reload the workspace as they do today.

### 3.3 Visible Text Localization

Route hardcoded user-facing labels through i18n in the affected live
views.

Minimum required replacements:

| File | Current visible text | Target key family |
|---|---|---|
| `frontend-admin/src/views/search/index.vue` | `Mail`, `Docs`, `Sheets`, `Drive`, `Contacts`, `Notes`, `Community`, `Facets` | `route.*` and `page.search.*` |
| `frontend-admin/src/views/contacts/index.vue` | `CSV`, `Duplicates`, `Merge duplicates`, `CSV content`, `Import` | `page.contacts.*` |
| `frontend-admin/src/views/meet/index.vue` | `From`, `To`, `Offer`, `Answer`, `ICE` | `page.meet.*` |
| `frontend-admin/src/views/wallet/index.vue` | `PENDING`, `SIGNED`, `BROADCASTED`, `CONFIRMED` | `page.wallet.*` |

The new keys must be present in `zh-cn`, `zh-tw`, and `en-us` locale
files so `pnpm --dir frontend-admin check:i18n` remains authoritative.

### 3.4 Search Interaction Cleanup

Improve `frontend-admin/src/views/search/index.vue` without changing
its API contract.

Required behavior:

- Module options use localized labels.
- Facet title is localized.
- Search result item click remains available.
- Existing `q` query-param deep link remains supported.
- The existing `types` selection may stay local state in this slice; it
  is not promoted to a URL contract unless the implementation can do so
  without broad router changes.

### 3.5 Targeted Verification

Add or update lightweight contract coverage where it directly protects
the baseline.

Required checks:

- A frontend contract test prevents the specific hardcoded labels above
  from returning to the affected view files.
- Existing i18n parity remains green.
- Existing style discipline remains green.
- TypeScript/Vue typecheck remains green.
- Existing browser/a11y gates remain compatible with shell semantic
  changes.

## 4. Out Of Scope

| Item | Reason |
|---|---|
| Recreating or modifying `frontend-v2` | The retired frontend is explicitly out of the current product topology |
| New product modules or routes | This is UX hardening, not feature expansion |
| Visual theme rewrite, new palette, font replacement, or card redesign | Higher risk and not needed to close the identified baseline gaps |
| Replacing Naive UI or Soybean Admin shell primitives | Conflicts with current frontend architecture |
| Full 21-view redesign | Too broad for a single implementation plan; this spec targets high-confidence baseline defects |
| Adding fallback or fake API success paths | Violates the repository debug-first policy |

## 5. Architecture

### 5.1 Shell Layer

`GlobalContent` remains the route-content owner. The new main landmark
wraps the routed component and does not add state. This keeps routing,
cache, transitions, and reload behavior centralized.

### 5.2 Page State Layer

`PageStateWrapper` remains the single five-state primitive. `home`
adopts it instead of introducing a new page-state abstraction.

The page stores raw request failures in an internal `error` ref and
passes the truthy state to `PageStateWrapper`. Error rendering continues
through existing `ErrorState`, which maps to localized copy and avoids
dumping raw stack or HTTP bodies into the UI.

### 5.3 Localization Layer

Locale keys extend existing page namespaces:

- `page.search.*`
- `page.contacts.*`
- `page.meet.*`
- `page.wallet.*`

Route names should use existing `route.*` keys where the label already
exists. New keys must be mirrored across all shipped locales.

## 6. Data Flow

### 6.1 Home Load

1. User opens `/home`.
2. `loadWorkspace()` sets `loading=true` and clears the prior load
   error.
3. The page requests summary, activity, and tasks concurrently.
4. If any response contains `error`, the page clears display data and
   sets `error`.
5. If all responses succeed, the page renders workspace content.
6. `PageStateWrapper` chooses loading, error, empty, or success.

This preserves explicit failure exposure. It does not mask failed
requests with placeholder data.

### 6.2 Search

1. User opens `/search` or `/search?q=value`.
2. Existing route-query sync sets the keyword.
3. User selects localized module labels and runs search.
4. API params keep using existing module type values.
5. Results and facets render with localized UI labels.

## 7. Error Handling

- Workspace request errors show the shared retryable page error.
- Task toggle failures show an explicit user-facing error notification.
- Search API failures continue avoiding fake results; this slice does
  not add synthetic fallback data.
- No implementation should catch and ignore failures solely to keep a
  page visually populated.

## 8. Testing And Validation

Minimum commands before declaring completion:

```bash
pnpm --dir frontend-admin typecheck
pnpm --dir frontend-admin check:i18n
pnpm --dir frontend-admin check:style-discipline
node --test frontend-admin/tests/v212-i18n-key-gate-contract.test.mjs frontend-admin/tests/v212-browser-gates-contract.test.mjs
```

If the implementation adds a dedicated contract test for hardcoded
labels, run that test explicitly as well.

If shell semantics affect browser behavior, run the relevant Playwright
a11y spec:

```bash
pnpm --dir frontend-admin test:e2e -- e2e/v22-commercial-a11y.spec.ts
```

## 9. Acceptance Criteria

- `/home` no longer silently renders blank or stale workspace panels
  after a failed primary load.
- Route content has a stable main landmark suitable for skip-link and
  screen-reader navigation.
- The hardcoded labels listed in §3.3 are routed through i18n and
  mirrored across shipped locales.
- Search module labels are localized while API values remain unchanged.
- The targeted contract test prevents regression for the cleaned labels.
- Required validation commands pass.
- No files are added under `frontend-v2`.
- No fake success, mock billing/license, silent fallback, or swallowed
  API failure is introduced.
