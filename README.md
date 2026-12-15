# RiderQueue — Live Store Queue Leaderboard

Focused Android app for two-wheeler delivery riders showing a live shared store queue leaderboard:
- **At Store · Waiting Line**: Riders inside the `200m` store geofence (or checked in via QR / tap), ordered FIFO by server arrival time.
- **Returning to Store · Live ETA**: Riders heading back from deliveries outside the store, ranked dynamically by smoothed live ETA and distance.

## Default Store Coordinates
Configured in [`Config.kt`](app/src/main/java/com/example/riderqueue/Config.kt):
- Latitude: `22.539589297032663`
- Longitude: `88.26112616209282`
- Geofence enter radius: `200m` (`280m` exit hysteresis to prevent GPS jitter at store parking)

## Live Shared Sync (Supabase Postgres + Realtime)
Pre-configured out of the box to connect to the `GigRider` Supabase project (`https://ladjtpgqjvqoxhwwushx.supabase.co`) using its publishable key and RLS-protected [`supabase/schema.sql`](supabase/schema.sql).
- You can override the project URL or key anytime via **Settings** inside the app or via `SUPABASE_URL` / `SUPABASE_ANON_KEY` GitHub Actions secrets.

## GitHub Actions Cloud APK Build
Push to `main` (or trigger `Build RiderQueue APK` manually via **Actions -> Run workflow**).
The workflow runs `gradle testDebugUnitTest` and `gradle assembleDebug`, then uploads `RiderQueue-debug-apk` (`app-debug.apk`).
