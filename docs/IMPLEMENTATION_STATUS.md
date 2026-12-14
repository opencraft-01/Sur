# Implementation status (6.9.115) — nothing here was compiled or run on a phone

Done in code: Firebase Gradle + google-services; config models, validator, offline cache, single real-time listener with retry;
Home rows (hide/rename/limit/order/layout/preferred extension); hero from remote items; Upcoming (4 source modes, position, limits);
device report + app inventory; sign-in / create-account screens; firestore.rules; setup docs.

Not done / unverified:
- Never compiled: Firebase API calls, plugin 4.4.3 with AGP 9.1.1 and BoM 33.16.0 are unchecked.
- The admin app (P-B-ADMIN) is a separate project; its row/upcoming managers and publish writes are not part of this zip.
- Manual-selection and dynamic-category rows are not implemented. Row `hideDuplicate` is parsed, not applied.
- Hero uses title/query/year/preferred extension only; `type`, `imdbId`, `tmdbId` are parsed but unused.
- Row identity is name-based: the same row name from two extensions is one row.
- Extension search availability is reported as `not_tested`. No manual "refresh now" button.
- Firestore rules were not run in the emulator.
- Auth needs Email/Password enabled in the console. Password reset e-mail depends on the console template.
