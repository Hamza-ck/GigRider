# GigRider
Live shared store queue board and dynamic map for two-wheeler delivery riders (auto-joins inside 200m, tracks returning riders with live ETA).

## Build
- Web UI: `cd web && npm install && npm run build` (bundles into `app/src/main/assets/web/`).
- Android tests & APK: `gradle testDebugUnitTest assembleDebug` (or push to `main` for GitHub Actions).

## Secrets & Keys
Set `SUPABASE_URL`, `SUPABASE_ANON_KEY` (publishable key), and optional `CARTO_API_KEY` in GitHub Actions Secrets (`Settings -> Secrets and variables -> Actions`) or Gradle `-P` / env vars; they inject via `BuildConfig` (blank CARTO falls back to Esri tiles; keys can also be entered in-app under Settings -> Advanced).
