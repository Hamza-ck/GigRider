# RiderQueue — Live Store Queue Leaderboard & Map

Focused Android app for two-wheeler delivery riders featuring a **Tailwind CSS + Framer Motion** UI, **live dynamic Leaflet map**, and **automatic GPS coordinate geofencing**:
- **Automatic Queue Entry (Zero QR)**: Background GPS monitors distance to the store (`22.539589297032663, 88.26112616209282`). Entering the `200m` store geofence automatically adds the rider to **At Store · Waiting**; departing beyond `280m` tracks **Returning · Live ETA** dynamically.
- **Live Dynamic Map Showcase**: Shows the store `200m` geofence circle, waiting riders at the store, and returning riders moving live with ETA/rank pins and heading vectors.
- **Live Shared Sync**: Connected to the `GigRider` Supabase Postgres + Realtime project (`https://ladjtpgqjvqoxhwwushx.supabase.co`).

## Local Web Build
```sh
cd web
npm install
npm run build
```
Outputs the bundled UI into `app/src/main/assets/web/`, loaded inside `MainActivity` via `WebViewAssetLoader`.

## GitHub Actions Cloud APK Build
Push to `main` (or run **Build RiderQueue APK** in GitHub Actions) to build the web UI, run unit tests (`gradle testDebugUnitTest`), and package `RiderQueue-debug-apk`.
