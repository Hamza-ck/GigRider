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
1. Run [`supabase/schema.sql`](supabase/schema.sql) once in your Supabase SQL Editor.
2. Configure your **Supabase Project URL** and **Supabase Anon Key** either:
   - Directly inside the app (**Settings** icon -> paste URL & Anon Key), or
   - As GitHub Actions repository secrets `SUPABASE_URL` and `SUPABASE_ANON_KEY` before building the APK.

## GitHub Actions Cloud APK Build
Push to `main` (or trigger `Build RiderQueue APK` manually via **Actions -> Run workflow**).
The workflow runs `gradle testDebugUnitTest` and `gradle assembleDebug`, then uploads `RiderQueue-debug-apk` (`app-debug.apk`).
