# PrimeBox — Firebase remote control

Plan: Spark (free). No Cloud Functions. The app holds only the public `google-services.json`; no private keys.

## Console steps
1. Project `primebox-admin`, Android app `com.primebox.app` (already in `app/google-services.json`).
2. Build → Authentication → enable **Email/Password** (needed for the app's sign-in page and for the admin app).
3. Build → Firestore → create the database, then paste `firebase/firestore.rules` and publish.
4. Make an admin: sign in once with the admin account, copy its UID, create `admins/{uid}` by hand with `active: true`, `role: "admin"`.

## Documents the app reads
`config/published` — the manifest (and the config itself when small):
`schemaVersion` (1), `publishId`, `version` (integer, only ever grows), `publishedAt`, `publishedBy`,
`heroItems[]`, `homeRows[]`, `upcomingConfig`, `extensionConfiguration[]`, `globalSettings{heroEnabled}`,
optional `snapshotPath` (e.g. `configVersions/12`) when the config is too big for one document (limit 900 000 bytes).

Publishing: validate → write immutable `configVersions/{version}` → update `config/published` → add `publishHistory`.
Rollback is a **new publish with a higher version** that copies an older snapshot; the app ignores lower versions.

## What the app writes
`deviceReports/{installationId}` — sync status, versions, step statuses (`configReceived`, `configValidated`, `homeDataLoaded`, `upcomingDataLoaded`, `displayPrepared`, `heroSearch`).
`appInventory/{installationId}` — discovered Home rows (stable id = `row_` + hash of the row name), extensions, and upcoming titles with their extension-supplied poster/date.

## App behaviour
- Config is cached on the phone, so Home works offline with the last good config.
- A config that fails validation is ignored and the previous one stays.
- Hero items are only searched in the installed extensions; the extension's own poster is used.
- Upcoming dates are never invented; a title without a date can be hidden (`hideUnknownDate`).
