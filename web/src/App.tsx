import { useCallback, useEffect, useState } from 'react';
import { AnimatePresence, LayoutGroup, motion } from 'framer-motion';
import {
  Bike,
  Gauge,
  MapPin,
  Navigation,
  Pause,
  Play,
  RefreshCw,
  Settings,
  Store,
  X,
} from 'lucide-react';
import { bridge, readInitialState, subscribeToNativeState } from './bridge';
import { ReturningRiderCard, WaitingRiderCard } from './components/LeaderboardCards';
import { LiveQueueMap } from './components/LiveQueueMap';
import { SettingsModal } from './components/SettingsModal';
import type { ConnectionState, RiderAppState, RiderStatus, ThemePreference } from './types';

function readThemePreference(): ThemePreference {
  try {
    const val = localStorage.getItem('color-scheme');
    if (val === 'light' || val === 'dark') return val;
  } catch {
    // Ignore storage errors
  }
  return 'system';
}

function resolveIsDark(pref: ThemePreference): boolean {
  if (pref === 'dark') return true;
  if (pref === 'light') return false;
  return typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches;
}

function connectionBadgeInfo(state: ConnectionState): { label: string; cls: string } {
  switch (state) {
    case 'LIVE_REALTIME':
      return { label: 'LIVE · RT', cls: 'bg-emerald-500/20 text-emerald-500 border-emerald-500/40' };
    case 'POLLING_FALLBACK':
      return { label: 'LIVE · SYNC', cls: 'bg-sky-500/20 text-sky-500 border-sky-500/40' };
    case 'CONNECTING':
      return { label: 'CONNECTING', cls: 'bg-amber-500/20 text-amber-500 border-amber-500/40' };
    case 'UNCONFIGURED':
      return { label: 'SETUP NEEDED', cls: 'bg-yellow-400/25 text-yellow-600 dark:text-yellow-300 border-yellow-400/50' };
  }
}

function statusPillInfo(status: RiderStatus): { label: string; cls: string } {
  switch (status) {
    case 'WAITING':
      return { label: 'AT STORE · IN QUEUE', cls: 'bg-emerald-500/15 text-emerald-600 dark:text-emerald-400' };
    case 'RETURNING':
      return { label: 'RETURNING · LIVE ETA', cls: 'bg-amber-500/15 text-amber-600 dark:text-amber-400' };
    case 'ON_DELIVERY':
      return { label: 'OUT ON DELIVERY', cls: 'bg-sky-500/15 text-sky-600 dark:text-sky-400' };
    case 'OFFLINE':
      return { label: 'GPS PAUSED', cls: 'bg-slate-500/15 text-[var(--ink-muted)]' };
  }
}

export function App() {
  const [appState, setAppState] = useState<RiderAppState>(() => readInitialState());
  const [themePref, setThemePref] = useState<ThemePreference>(() => readThemePreference());
  const [isDark, setIsDark] = useState<boolean>(() => resolveIsDark(readThemePreference()));
  const [mapExpanded, setMapExpanded] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [selectedRiderId, setSelectedRiderId] = useState<string | null>(null);
  const [focusTarget, setFocusTarget] = useState<{ lat: number; lng: number; seq: number } | null>(null);

  // Sync native bridge updates
  useEffect(() => subscribeToNativeState(setAppState), []);

  // Theme management per dark-mode-toggle guide (handles OS changes + storage events)
  const applyThemePreference = useCallback((pref: ThemePreference) => {
    setThemePref(pref);
    const meta = document.querySelector('meta[name="color-scheme"]');
    if (pref === 'system') {
      try {
        localStorage.removeItem('color-scheme');
      } catch {
        // Ignore
      }
      if (meta) meta.setAttribute('content', 'light dark');
    } else {
      try {
        localStorage.setItem('color-scheme', pref);
      } catch {
        // Ignore
      }
      if (meta) meta.setAttribute('content', pref);
    }
    const nextDark = resolveIsDark(pref);
    setIsDark(nextDark);
    bridge.setSystemBarDark(nextDark);
  }, []);

  useEffect(() => {
    bridge.setSystemBarDark(isDark);
  }, [isDark]);

  useEffect(() => {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const onMqChange = () => {
      if (themePref === 'system') {
        const nextDark = mq.matches;
        setIsDark(nextDark);
        bridge.setSystemBarDark(nextDark);
      }
    };
    const onStorage = (e: StorageEvent) => {
      if (e.key === 'color-scheme') {
        const nextPref = readThemePreference();
        setThemePref(nextPref);
        setIsDark(resolveIsDark(nextPref));
      }
    };
    mq.addEventListener('change', onMqChange);
    window.addEventListener('storage', onStorage);
    return () => {
      mq.removeEventListener('change', onMqChange);
      window.removeEventListener('storage', onStorage);
    };
  }, [themePref]);

  const { leaderboard, settings, localState, permissions } = appState;
  const connBadge = connectionBadgeInfo(appState.connectionState);
  const selfPill = statusPillInfo(leaderboard.selfPosition.status);
  const hasGpsFix = localState.lastUpdatedAtMs > 0;

  const focusRider = (riderId: string, lat: number, lng: number) => {
    setSelectedRiderId(riderId);
    setFocusTarget((prev) => ({ lat, lng, seq: (prev?.seq ?? 0) + 1 }));
  };

  const handleSelectRiderFromMap = useCallback(
    (riderId: string) => {
      setSelectedRiderId(riderId);
      const w = leaderboard.waiting.find((x) => x.riderId === riderId);
      if (w) {
        setFocusTarget((prev) => ({ lat: w.lat, lng: w.lng, seq: (prev?.seq ?? 0) + 1 }));
        return;
      }
      const r = leaderboard.returning.find((x) => x.riderId === riderId);
      if (r) {
        setFocusTarget((prev) => ({ lat: r.lat, lng: r.lng, seq: (prev?.seq ?? 0) + 1 }));
      }
    },
    [leaderboard.waiting, leaderboard.returning]
  );

  return (
    <div className="min-h-dvh bg-[var(--bg-canvas)] text-[var(--ink-primary)] safe-bottom">
      <header className="sticky top-0 z-30 border-b border-[var(--border-subtle)] bg-[var(--bg-surface)]/95 px-4 pb-3 backdrop-blur safe-top">
        <div className="mx-auto flex max-w-2xl items-center justify-between gap-2">
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-base font-black tracking-tight text-[var(--ink-primary)]">
                Store Queue Live
              </h1>
              <span
                className={`rounded-full border px-2 py-0.5 text-[10px] font-black tracking-wide ${connBadge.cls}`}
              >
                {connBadge.label}
              </span>
            </div>
            <p className="truncate text-xs font-medium text-[var(--ink-muted)]">
              {settings.store.storeName} · Auto GPS Geofence (200m)
            </p>
          </div>

          <div className="flex shrink-0 items-center gap-1.5">
            <button
              type="button"
              onClick={() => bridge.refreshNow()}
              aria-label="Refresh live queue"
              className="flex items-center justify-center rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-2 text-[var(--ink-primary)] active:scale-95"
            >
              <RefreshCw
                className={`h-4 w-4 ${appState.isSyncing ? 'animate-spin' : ''}`}
                aria-hidden="true"
              />
            </button>
            <button
              type="button"
              onClick={() => setSettingsOpen(true)}
              aria-label="Open rider and store settings"
              className="flex items-center justify-center rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-2 text-[var(--ink-primary)] active:scale-95"
            >
              <Settings className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto flex max-w-2xl flex-col gap-3.5 px-3.5 pt-3.5">
        {/* Status / Sync banners */}
        <AnimatePresence>
          {appState.statusBanner && (
            <motion.div
              key="status-banner"
              initial={{ opacity: 0, y: -8 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -8 }}
              role="status"
              aria-live="polite"
              className="flex items-center justify-between gap-2 rounded-2xl border border-yellow-400/60 bg-yellow-400/15 px-3.5 py-2.5 text-xs font-bold text-[var(--ink-primary)]"
            >
              <span>{appState.statusBanner}</span>
              <button
                type="button"
                onClick={() => bridge.dismissBanner()}
                aria-label="Dismiss status message"
                className="flex items-center justify-center rounded-lg p-1 text-[var(--ink-primary)]"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            </motion.div>
          )}
          {appState.syncError && (
            <motion.div
              key="sync-error"
              initial={{ opacity: 0, y: -8 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -8 }}
              role="alert"
              className="rounded-2xl border border-red-500/40 bg-red-500/10 px-3.5 py-2.5 text-xs font-bold text-red-500"
            >
              {appState.syncError}
            </motion.div>
          )}
        </AnimatePresence>

        {/* Live Dynamic Map Showcase */}
        <LiveQueueMap
          store={settings.store}
          waiting={leaderboard.waiting}
          returning={leaderboard.returning}
          selfLat={localState.lastLat}
          selfLng={localState.lastLng}
          hasGpsFix={hasGpsFix}
          isDark={isDark}
          cartoApiKey={settings.cartoApiKey}
          expanded={mapExpanded}
          focusTarget={focusTarget}
          onToggleExpand={() => setMapExpanded((v) => !v)}
          onSelectRider={handleSelectRiderFromMap}
        />

        {/* Auto-GPS Self Telemetry & Controls Card */}
        <motion.section
          layout
          aria-label="Your live queue status"
          className="rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-4 shadow-sm"
        >
          <div className="flex items-center justify-between gap-2">
            <div className="flex min-w-0 flex-wrap items-center gap-2">
              <span className={`rounded-lg px-2.5 py-1 text-[11px] font-black ${selfPill.cls}`}>
                {selfPill.label}
              </span>
              <button
                type="button"
                onClick={() => setSettingsOpen(true)}
                className="truncate text-xs font-bold text-[var(--ink-muted)] underline-offset-2 hover:underline"
              >
                {settings.riderName}
                {settings.bikeTag ? ` · ${settings.bikeTag}` : ''}
              </button>
            </div>

            <button
              type="button"
              onClick={() =>
                appState.isTrackingServiceRunning ? bridge.stopGps() : bridge.startGps()
              }
              className={`inline-flex shrink-0 items-center gap-1.5 rounded-xl px-3 py-2 text-xs font-extrabold transition active:scale-95 ${
                appState.isTrackingServiceRunning
                  ? 'bg-emerald-500/15 text-emerald-600 dark:text-emerald-400'
                  : 'bg-yellow-400 text-slate-950 shadow-sm'
              }`}
            >
              {appState.isTrackingServiceRunning ? (
                <>
                  <Pause className="h-3.5 w-3.5" aria-hidden="true" />
                  Auto GPS On
                </>
              ) : (
                <>
                  <Play className="h-3.5 w-3.5" aria-hidden="true" />
                  {permissions.hasLocationPermission ? 'Start Auto GPS' : 'Enable GPS'}
                </>
              )}
            </button>
          </div>

          <div className="mt-3 space-y-1">
            <h2 className="text-xl font-black tracking-tight text-[var(--ink-primary)]">
              {leaderboard.selfPosition.headline}
            </h2>
            <p className="text-xs font-medium text-[var(--ink-muted)]">
              {leaderboard.selfPosition.subline}
            </p>
          </div>

          {/* Live coordinate telemetry strip */}
          <div className="mt-3 grid grid-cols-3 gap-2 rounded-xl bg-[var(--bg-elevated)] p-2.5 text-center">
            <div>
              <div className="text-[10px] font-bold uppercase text-[var(--ink-muted)]">Distance</div>
              <div className="mt-0.5 inline-flex items-center gap-1 text-xs font-black text-[var(--ink-primary)]">
                <MapPin className="h-3 w-3 text-emerald-500" aria-hidden="true" />
                {hasGpsFix ? localState.distanceFormatted : 'Waiting fix'}
              </div>
            </div>
            <div>
              <div className="text-[10px] font-bold uppercase text-[var(--ink-muted)]">Speed</div>
              <div className="mt-0.5 inline-flex items-center gap-1 text-xs font-black text-[var(--ink-primary)]">
                <Gauge className="h-3 w-3 text-amber-500" aria-hidden="true" />
                {hasGpsFix ? localState.speedFormatted : '—'}
              </div>
            </div>
            <div>
              <div className="text-[10px] font-bold uppercase text-[var(--ink-muted)]">Return ETA</div>
              <div className="mt-0.5 inline-flex items-center gap-1 text-xs font-black text-[var(--ink-primary)]">
                <Navigation className="h-3 w-3 text-sky-500" aria-hidden="true" />
                {hasGpsFix ? localState.etaFormatted : '—'}
              </div>
            </div>
          </div>

          {/* Rider quick delivery state controls */}
          <div className="mt-3 flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => bridge.markOutOnDelivery()}
              className="inline-flex flex-1 items-center justify-center gap-1.5 rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2.5 text-xs font-extrabold text-[var(--ink-primary)] active:scale-95"
            >
              <Bike className="h-4 w-4 text-sky-500" aria-hidden="true" />
              Got Order
            </button>
            <button
              type="button"
              onClick={() => bridge.markHeadingBack()}
              className="inline-flex flex-1 items-center justify-center gap-1.5 rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2.5 text-xs font-extrabold text-[var(--ink-primary)] active:scale-95"
            >
              <Navigation className="h-4 w-4 text-amber-500" aria-hidden="true" />
              Heading Back
            </button>
            {leaderboard.selfPosition.status !== 'OFFLINE' && (
              <button
                type="button"
                onClick={() => bridge.leaveQueue()}
                className="rounded-xl border border-[var(--border-subtle)] px-3 py-2.5 text-xs font-bold text-[var(--ink-muted)] active:scale-95"
              >
                Leave
              </button>
            )}
          </div>
        </motion.section>

        {/* Live Counters */}
        <section aria-label="Queue totals" className="grid grid-cols-3 gap-2.5">
          <div className="flex items-center justify-between rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2.5">
            <span className="text-xs font-bold text-[var(--ink-muted)]">Waiting</span>
            <span className="rounded-lg bg-emerald-500/15 px-2 py-0.5 text-sm font-black text-emerald-600 dark:text-emerald-400">
              {leaderboard.waiting.length}
            </span>
          </div>
          <div className="flex items-center justify-between rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2.5">
            <span className="text-xs font-bold text-[var(--ink-muted)]">Returning</span>
            <span className="rounded-lg bg-amber-500/15 px-2 py-0.5 text-sm font-black text-amber-600 dark:text-amber-400">
              {leaderboard.returning.length}
            </span>
          </div>
          <div className="flex items-center justify-between rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2.5">
            <span className="text-xs font-bold text-[var(--ink-muted)]">Out</span>
            <span className="rounded-lg bg-sky-500/15 px-2 py-0.5 text-sm font-black text-sky-600 dark:text-sky-400">
              {leaderboard.onDeliveryCount}
            </span>
          </div>
        </section>

        {/* Leaderboard Lists with Framer Motion layout animations */}
        <LayoutGroup>
          <section aria-labelledby="waiting-heading" className="space-y-2.5">
            <div className="flex items-center justify-between px-1">
              <h2
                id="waiting-heading"
                className="inline-flex items-center gap-1.5 text-xs font-black uppercase tracking-wider text-[var(--ink-primary)]"
              >
                <Store className="h-4 w-4 text-emerald-500" aria-hidden="true" />
                At Store · Waiting ({leaderboard.waiting.length})
              </h2>
              <span className="text-[11px] font-medium text-[var(--ink-muted)]">
                Auto-joined inside 200m
              </span>
            </div>

            {leaderboard.waiting.length === 0 ? (
              <div className="rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-4 text-xs font-medium text-[var(--ink-muted)]">
                No riders inside the 200m store geofence right now.
              </div>
            ) : (
              <ol className="flex flex-col gap-2">
                <AnimatePresence mode="popLayout">
                  {leaderboard.waiting.map((item) => (
                    <WaitingRiderCard
                      key={item.riderId}
                      item={item}
                      selected={selectedRiderId === item.riderId}
                      onSelect={() => focusRider(item.riderId, item.lat, item.lng)}
                    />
                  ))}
                </AnimatePresence>
              </ol>
            )}
          </section>

          <section aria-labelledby="returning-heading" className="space-y-2.5 pb-4">
            <div className="flex items-center justify-between px-1">
              <h2
                id="returning-heading"
                className="inline-flex items-center gap-1.5 text-xs font-black uppercase tracking-wider text-[var(--ink-primary)]"
              >
                <Bike className="h-4 w-4 text-amber-500" aria-hidden="true" />
                Returning · Live ETA ({leaderboard.returning.length})
              </h2>
              <span className="text-[11px] font-medium text-[var(--ink-muted)]">
                Tap rider to locate on map
              </span>
            </div>

            {leaderboard.returning.length === 0 ? (
              <div className="rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-4 text-xs font-medium text-[var(--ink-muted)]">
                No riders currently heading back to the store.
              </div>
            ) : (
              <ol className="flex flex-col gap-2">
                <AnimatePresence mode="popLayout">
                  {leaderboard.returning.map((item) => (
                    <ReturningRiderCard
                      key={item.riderId}
                      item={item}
                      selected={selectedRiderId === item.riderId}
                      onSelect={() => focusRider(item.riderId, item.lat, item.lng)}
                    />
                  ))}
                </AnimatePresence>
              </ol>
            )}
          </section>
        </LayoutGroup>
      </main>

      <SettingsModal
        open={settingsOpen}
        appState={appState}
        themePreference={themePref}
        onChangeTheme={applyThemePreference}
        onClose={() => setSettingsOpen(false)}
      />
    </div>
  );
}
