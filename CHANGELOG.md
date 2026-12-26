# Changelog

## 2026-12-26 — Android 2.2: conflicts, routines and widget check-off

- Review card: an event that overlaps a Dayflow event, a device calendar entry (with calendar sync on) or a routine shows a warning and, if there is room before 21:00, a button that takes the next free time. Saving stays possible.
- "jeden Dienstag", "every Monday", "todos los martes", "täglich", "werktags" and similar with a time are saved as a routine (with its location) instead of a single event. No calendar entry and no reminder is created for it. Intervals and start or end dates stay single events.
- Homescreen widget: tasks have a circle that completes them in place.
- Tasks, reminders, the weekly review and reminder notifications no longer show an outdated "Tomorrow" or "Today"; the label follows the stored date.
- "um 15:30 Uhr" and "17:30h" no longer leave "Uhr" or "h" in the title.
- The date on Today follows the format of the app language.
- Dark mode: secondary buttons are no longer white, and switches that are off are visible.
- Settings show the installed version instead of a fixed number.
- A language picked for Dayflow in the Android settings is no longer reverted by the app.
- Large font sizes no longer cut off the last label in the bottom bar or wrap the times on Today.

## 2026-12-24 — Android: crash fix when sharing

- Sharing text with an event no longer crashes when the event cannot be added to the system calendar; the message with Retry and Close appears instead.

## Unreleased — Android: safer database updates

- A missing migration path no longer wipes the database. Installing an older build over a newer database now stops at launch and keeps the data; install the newer build again. Builds up to 2.1 still wipe on downgrade.
- Before the database changes version (update or downgrade), a copy is saved in app-private storage (`no_backup/db-backups`). "Reset" deletes these copies.

## 2026-12-25 — Android: bug fixes

- All-day calendar events no longer appear one day early west of UTC (weekly review, Today, briefing, widget).
- Model ids containing `@` are kept instead of silently replaced by the default model.
- An unreadable PDF or image, or a failed transcript, is no longer sent to a cloud provider as an empty request.
- Import limits raised to 20 000 entries and 10 MB so that large own backups can be restored.
- ICS entries with UIDs longer than 200 characters are no longer merged.
- Import counts already scheduled reminders against the 400-alarm limit.

## 2026-12-23 — Android: weekly review

- New screen (calendar icon on Today): done, moved and open for the week (Monday–Sunday; on Mondays the week just ended), with one-tap moving of open tasks to a free weekday of next week and up to two hints. Rule-based, on device.
- Database v3: completion and postponing are recorded. Items finished before the update do not count. Do not downgrade after installing: an older app wipes the database.
- "Clean up completed tasks" now archives (hidden from lists) and deletes after 15 days.
- Deleting an event now deletes its automatic reminder instead of marking it done.
## Unreleased — Android: local models

- OpenAI-compatible provider: a server address without a path gets `/v1`; a pasted `/chat/completions` is removed; a missing `http://` or `https://` is reported.
- Works with LM Studio (retry without `response_format`), text-only models (retry without the image) and reasoning models (`<think>` blocks removed).
- Connection test says when the provider is not configured instead of "Works".
- PDFs and audio are no longer handed to the OpenAI-compatible provider; only their recognized text is sent.
## 2026-12-24 — Android: export and import

- Settings → Your data: export events, tasks, reminders and personal context as JSON (complete backup) or ICS (for calendar apps).
- Import either format. Importing only adds entries; it never overwrites, deletes, or writes to the system calendar.
## 2026-12-23 — Android: homescreen widget

- 4×2 widget with the next three events, reminders and open tasks, following the system light/dark mode and the app language.
- Plus button opens the existing quick input; tapping the widget opens the app.
## 2026-12-23 — Android: quick-settings capture tile

- New tile "Dayflow capture" (EN/DE/ES) opens the input sheet with the keyboard up; voice recording is one more tap.
- Recording now stops (and is discarded) when you switch from the Voice tab to another tab.
- The input sheet stays open across rotation.

## 2026-11-23 — Website: simulator matches Android 2.1

- Phone simulator rebuilt after the Android 2.1 app: serif titles, date line, context note with ink rule, compact "Today, understood." list, planner timeline, floating bottom bar with the central Understand button, Context flow tab.
- Roadmap and feature sections reflect the shipped Android 2.0/2.1 release (no more "Coming soon" on live features); download link to the latest APK release.

## 2026-11-21 — Android 2.1: modernized design

- Editorial look in the Dayflow colors: serif headings, flat cards with hairlines, sentence-case labels.
- Today as a planner timeline (time column, ink rail), quiet context note, compact "Today, understood." list.
- Floating bottom bar; content scrolls underneath.
- Official symbol as vector (traced 1:1 from the PNG), theme-aware in light and dark mode; launcher icon on linen with a monochrome variant.

## 2026-11-21 — Android 2.0: all website features implemented

- Real on-device understanding (replaces the mock engine): date/time resolver (EN/DE/ES), OCR for screenshots, PDF reading, voice transcription.
- Google Calendar sync via the calendar provider (write, live read, delete), local "Dayflow" calendar fallback.
- Notification suggestions with Add/Review actions and overlay popup; reminders with Done/Snooze, restored after reboot.
- Smart verified actions with draft confirmation, editable verification card, personal context, automations, activity log.
- Multi-provider settings: on-device, Gemini, Anthropic-compatible, OpenAI-compatible (incl. Ollama) with connection test.
- Screen agent works across apps (open_app action, selection state, step history, real Stop) with any configured provider.
- Fixed: missing bubble service (build), Intelligence screen wired to real features, missing strings, dialogs ignoring the app language, typography colors breaking buttons/dark mode.

All notable changes merged into `main` on 2026-09-25.

## 2026-09-25 — Integration merge

- Merged branches: `website`, `android`, `develop` into `main` via integration branch `merge/all-into-main`.
- Updated and added developer documentation under `docs/` (architecture, development, design-system, README).
- Added a localized GitHub footer link (localized `en`/`de`/`es`) and small UI polish in the footer.
- Fixed dependency resolution by adding a compatible `esbuild@^0.28` devDependency to satisfy `vite@8.3.1`.
- Verified `npm ci` and `npm run build` locally; production `dist/` builds successfully.

Notes:
- The integration was performed non-destructively and pushed to `origin/main`.
- The temporary integration branch `merge/all-into-main` was removed after the merge.
