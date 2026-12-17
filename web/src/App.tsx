import { useCallback, useEffect, useState } from 'react';
import { AnimatePresence, LayoutGroup, motion } from 'framer-motion';
import {
  ArrowRight,
  Bike,
  Home,
  MapPin,
  Radio,
  RefreshCw,
  SlidersHorizontal,
  Store,
  Users,
  X,
} from 'lucide-react';
import { bridge, readInitialState, subscribeToNativeState } from './bridge';
import { ReturningRiderCard, WaitingRiderCard } from './components/LeaderboardCards';
import { LiveQueueMap } from './components/LiveQueueMap';
import { SettingsModal } from './components/SettingsModal';
import type { ConnectionState, RiderAppState, ThemePreference } from './types';

type NavTab = 'home' | 'queue' | 'map';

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

function connectionBadgeInfo(state: ConnectionState): { label: string; dotCls: string } {
  switch (state) {
    case 'LIVE_REALTIME':
      return { label: 'LIVE · RT', dotCls: 'bg-[#20C95A]' };
    case 'POLLING_FALLBACK':
      return { label: 'LIVE · SYNC', dotCls: 'bg-[#20C95A]' };
    case 'CONNECTING':
      return { label: 'CONNECTING', dotCls: 'bg-amber-500' };
    case 'UNCONFIGURED':
      return { label: 'SETUP NEEDED', dotCls: 'bg-red-500' };
  }
}

function riderInitials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'GR';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[1][0]}`.toUpperCase();
}

export function App() {
  const [appState, setAppState] = useState<RiderAppState>(() => readInitialState());
  const [themePref, setThemePref] = useState<ThemePreference>(() => readThemePreference());
  const [isDark, setIsDark] = useState<boolean>(() => resolveIsDark(readThemePreference()));
  const [activeTab, setActiveTab] = useState<NavTab>('home');
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [selectedRiderId, setSelectedRiderId] = useState<string | null>(null);
  const [focusTarget, setFocusTarget] = useState<{ lat: number; lng: number; seq: number } | null>(null);

  // Sync native bridge updates
  useEffect(() => subscribeToNativeState(setAppState), []);

  // Theme management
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

  const { leaderboard, settings, localState } = appState;
  const connBadge = connectionBadgeInfo(appState.connectionState);
  const hasGpsFix = localState.lastUpdatedAtMs > 0;
  const selfStatus = leaderboard.selfPosition.status;
  const isOnline = appState.isTrackingServiceRunning;
  const totalActive = leaderboard.waiting.length + leaderboard.returning.length;

  const handleCloseSettings = useCallback(() => setSettingsOpen(false), []);

  const primaryAction = (() => {
    if (!isOnline || selfStatus === 'OFFLINE') {
      return {
        label: 'Start GPS',
        heroLabel: 'Go Online',
        onClick: () => bridge.startGps(),
      };
    }
    if (selfStatus === 'WAITING') {
      return {
        label: 'Got Order',
        heroLabel: 'Got Order',
        onClick: () => bridge.markOutOnDelivery(),
      };
    }
    if (selfStatus === 'ON_DELIVERY') {
      return {
        label: 'Heading Back',
        heroLabel: 'Heading Back',
        onClick: () => bridge.markHeadingBack(),
      };
    }
    return {
      label: 'Refresh ETA',
      heroLabel: 'Open Map',
      onClick: () => bridge.refreshNow(),
      onHeroClick: () => setActiveTab('map'),
    };
  })();

  const secondaryAction = (() => {
    if (selfStatus !== 'OFFLINE') {
      return {
        label: 'Leave queue',
        onClick: () => bridge.leaveQueue(),
      };
    }
    if (isOnline) {
      return {
        label: 'Pause GPS',
        onClick: () => bridge.stopGps(),
      };
    }
    return {
      label: 'Settings',
      onClick: () => setSettingsOpen(true),
    };
  })();

  const statusHeading = (() => {
    switch (selfStatus) {
      case 'WAITING':
        return `${settings.store.storeName} · In waiting line`;
      case 'RETURNING':
        return `${settings.store.storeName} · Returning`;
      case 'ON_DELIVERY':
        return `${settings.store.storeName} · Out on delivery`;
      case 'OFFLINE':
        return `${settings.store.storeName} · Auto-queue within 200m`;
    }
  })();

  const focusRider = (riderId: string, lat: number, lng: number, switchToMap = false) => {
    setSelectedRiderId(riderId);
    setFocusTarget((prev) => ({ lat, lng, seq: (prev?.seq ?? 0) + 1 }));
    if (switchToMap) {
      setActiveTab('map');
    }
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

  const selectedRiderSummary = (() => {
    if (!selectedRiderId) return null;
    const w = leaderboard.waiting.find((x) => x.riderId === selectedRiderId);
    if (w) {
      return {
        name: w.riderName,
        badge: `#${w.waitPosition} Waiting`,
        meta: `${w.distanceFormatted} · ${w.waitFormatted}`,
      };
    }
    const r = leaderboard.returning.find((x) => x.riderId === selectedRiderId);
    if (r) {
      return {
        name: r.riderName,
        badge: `Est #${r.projectedOverallPosition}`,
        meta: `${r.etaFormatted} · ${r.distanceFormatted} · ${r.speedFormatted}`,
      };
    }
    return null;
  })();

  const waitingSection = (switchToMapOnTap: boolean, showSeeAll: boolean) => (
    <section aria-labelledby="waiting-heading" className="space-y-2.5">
      <div className="flex items-center justify-between gap-2 px-0.5">
        <h2
          id="waiting-heading"
          className="inline-flex items-center gap-2 text-lg font-bold tracking-tight text-[var(--ink-primary)]"
        >
          <span>At store</span>
          <span className="rounded-full bg-[#20C95A]/20 px-2.5 py-0.5 text-xs font-bold text-[#15803d] dark:text-[#34d399]">
            {leaderboard.waiting.length}
          </span>
        </h2>
        {showSeeAll && (
          <button
            type="button"
            onClick={() => setActiveTab('queue')}
            className="inline-flex items-center gap-1 rounded-lg px-2 py-1 text-xs font-semibold text-[var(--ink-primary)]"
          >
            <span>See all</span>
            <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        )}
      </div>

      {leaderboard.waiting.length === 0 ? (
        <p className="px-0.5 text-xs font-medium text-[var(--ink-muted)]">
          Nobody at the store yet
        </p>
      ) : (
        <ol className="flex flex-col gap-3">
          <AnimatePresence mode="popLayout">
            {leaderboard.waiting.map((item) => (
              <WaitingRiderCard
                key={item.riderId}
                item={item}
                selected={selectedRiderId === item.riderId}
                onSelect={() => focusRider(item.riderId, item.lat, item.lng, switchToMapOnTap)}
              />
            ))}
          </AnimatePresence>
        </ol>
      )}
    </section>
  );

  const returningSection = (switchToMapOnTap: boolean) => (
    <section aria-labelledby="returning-heading" className="space-y-2.5">
      <div className="flex items-center justify-between gap-2 px-0.5">
        <h2
          id="returning-heading"
          className="inline-flex items-center gap-2 text-lg font-bold tracking-tight text-[var(--ink-primary)]"
        >
          <span>Returning</span>
          <span className="rounded-full bg-[var(--bg-surface)] px-2.5 py-0.5 text-xs font-bold text-[var(--ink-primary)] border border-[var(--border-subtle)]">
            {leaderboard.returning.length}
          </span>
        </h2>
      </div>

      {leaderboard.returning.length === 0 ? (
        <p className="px-0.5 text-xs font-medium text-[var(--ink-muted)]">
          No one returning
        </p>
      ) : (
        <ol className="flex flex-col gap-3">
          <AnimatePresence mode="popLayout">
            {leaderboard.returning.map((item) => (
              <ReturningRiderCard
                key={item.riderId}
                item={item}
                selected={selectedRiderId === item.riderId}
                onSelect={() => focusRider(item.riderId, item.lat, item.lng, switchToMapOnTap)}
              />
            ))}
          </AnimatePresence>
        </ol>
      )}
    </section>
  );

  return (
    <div className="min-h-dvh bg-[var(--bg-canvas)] text-[var(--ink-primary)]">
      {/* Top Blinkit-style blue hero header */}
      <header className="blinkit-hero-bg px-4 pb-5 pt-[max(12px,env(safe-area-inset-top,0px))] text-white">
        <div className="mx-auto max-w-2xl">
          <div className="flex items-center justify-between gap-2">
            <button
              type="button"
              role="switch"
              aria-checked={isOnline}
              aria-label={isOnline ? 'Go Offline (pause GPS)' : 'Go Online (start GPS)'}
              onClick={() => (isOnline ? bridge.stopGps() : bridge.startGps())}
              className={`inline-flex h-11 items-center gap-2.5 rounded-full border border-white/25 px-1.5 transition-colors active:scale-95 ${
                isOnline ? 'bg-[#15803D] pl-3.5 pr-1.5' : 'bg-[#647082] pl-1.5 pr-3.5'
              }`}
            >
              {isOnline ? (
                <>
                  <span className="text-sm font-bold text-white">Online</span>
                  <span className="h-8 w-8 rounded-full bg-white shadow" aria-hidden="true" />
                </>
              ) : (
                <>
                  <span className="h-8 w-8 rounded-full bg-white shadow" aria-hidden="true" />
                  <span className="text-sm font-bold text-white">Offline</span>
                </>
              )}
            </button>

            <div className="flex shrink-0 items-center gap-2">
              <button
                type="button"
                onClick={() => bridge.refreshNow()}
                aria-label="Refresh live queue"
                className="flex h-11 w-11 items-center justify-center rounded-full bg-white text-[#111827] shadow-sm active:scale-95"
              >
                <RefreshCw
                  className={`h-4 w-4 ${appState.isSyncing ? 'animate-spin' : ''}`}
                  aria-hidden="true"
                />
              </button>

              <button
                type="button"
                onClick={() => setActiveTab('map')}
                aria-label={`${connBadge.label} — open live store map`}
                title={connBadge.label}
                className="relative flex h-11 w-11 items-center justify-center rounded-full bg-white text-[#111827] shadow-sm active:scale-95"
              >
                <Radio className="h-4 w-4 text-[#184AD4]" aria-hidden="true" />
                <span
                  className={`absolute right-1.5 top-1.5 h-2.5 w-2.5 rounded-full ring-2 ring-white ${connBadge.dotCls}`}
                  aria-hidden="true"
                />
              </button>

              <button
                type="button"
                onClick={() => setSettingsOpen(true)}
                aria-label="Open rider and store settings"
                className="flex h-11 w-11 items-center justify-center rounded-full bg-white p-0.5 text-[#111827] shadow-sm active:scale-95"
              >
                <span className="flex h-full w-full items-center justify-center rounded-full bg-[#184AD4] text-xs font-bold text-white">
                  {riderInitials(settings.riderName)}
                </span>
              </button>
            </div>
          </div>

          {activeTab === 'home' && (
            <div className="mt-4 flex items-center justify-between gap-4">
              <div className="min-w-0 flex-1 space-y-2.5">
                <div className="flex items-center gap-1.5 text-xs font-semibold text-white/90">
                  <Store className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                  <span className="truncate">{settings.store.storeName}</span>
                </div>

                <h1 className="text-lg font-bold leading-snug text-white">
                  {leaderboard.selfPosition.headline}
                </h1>

                <button
                  type="button"
                  onClick={primaryAction.onHeroClick ?? primaryAction.onClick}
                  className="inline-flex min-h-[40px] items-center justify-center rounded-full bg-white px-5 py-2 text-sm font-bold text-[#184AD4] shadow-sm active:scale-95"
                >
                  {primaryAction.heroLabel}
                </button>
              </div>

              <div
                aria-hidden="true"
                className="flex h-24 w-24 shrink-0 flex-col items-center justify-center rounded-full border-4 border-amber-300/90 bg-white/15 px-2 text-center shadow-lg backdrop-blur-sm"
              >
                <span className="text-xs font-semibold text-amber-200">Store Queue</span>
                <span className="text-lg font-black leading-tight text-white">
                  {leaderboard.waiting.length}
                </span>
                <span className="text-xs font-semibold text-white/90">
                  +{leaderboard.returning.length} back
                </span>
              </div>
            </div>
          )}
        </div>
      </header>

      <main className="mx-auto flex max-w-2xl flex-col gap-4 px-4 pb-24 pt-4">
        <AnimatePresence>
          {appState.statusBanner && (
            <motion.div
              key="status-banner"
              initial={{ opacity: 0, y: -8 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -8 }}
              role="status"
              aria-live="polite"
              className="flex items-center justify-between gap-3 rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-4 py-2.5 text-xs font-semibold text-[var(--ink-primary)] shadow-sm"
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
              className="rounded-2xl border border-red-500/30 bg-[var(--bg-surface)] px-4 py-2.5 text-xs font-semibold text-red-600 shadow-sm dark:text-red-400"
            >
              {appState.syncError}
            </motion.div>
          )}
        </AnimatePresence>

        {activeTab === 'home' && (
          <>
            {/* Today's progress-style white summary card */}
            <section aria-labelledby="today-status-heading" className="space-y-2.5">
              <h2
                id="today-status-heading"
                className="px-0.5 text-lg font-bold tracking-tight text-[var(--ink-primary)]"
              >
                Today&apos;s status
              </h2>

              <div className="rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-4 shadow-sm">
                <div className="grid grid-cols-3 divide-x divide-[var(--border-subtle)] text-center">
                  <div className="px-2">
                    <div className="text-sm font-black text-[var(--ink-primary)]">
                      {hasGpsFix ? localState.distanceFormatted : '—'}
                    </div>
                    <div className="mt-0.5 text-xs font-medium text-[var(--ink-muted)]">
                      Distance
                    </div>
                  </div>
                  <div className="px-2">
                    <div
                      className={`text-sm font-black ${
                        selfStatus === 'RETURNING'
                          ? 'text-amber-700 dark:text-amber-400'
                          : 'text-[var(--ink-primary)]'
                      }`}
                    >
                      {hasGpsFix ? localState.etaFormatted : '—'}
                    </div>
                    <div className="mt-0.5 text-xs font-medium text-[var(--ink-muted)]">ETA</div>
                  </div>
                  <div className="px-2">
                    <div className="text-sm font-black text-[var(--ink-primary)]">
                      {leaderboard.waiting.length} · {leaderboard.returning.length}
                    </div>
                    <div className="mt-0.5 text-xs font-medium text-[var(--ink-muted)]">
                      Wait · Back
                    </div>
                  </div>
                </div>

                <div className="mt-4 border-t border-[var(--border-subtle)] pt-3.5">
                  <p className="text-sm font-bold text-[var(--ink-primary)]">{statusHeading}</p>
                  <p className="mt-0.5 text-xs text-[var(--ink-muted)]">
                    {leaderboard.selfPosition.subline}
                  </p>
                </div>

                <div className="mt-4 grid grid-cols-2 gap-3">
                  <button
                    type="button"
                    onClick={secondaryAction.onClick}
                    className="flex min-h-[44px] items-center justify-center rounded-xl border border-[#D1D5DB] bg-[var(--bg-surface)] px-3 py-2.5 text-sm font-semibold text-[var(--ink-primary)] active:scale-[0.98] dark:border-slate-600"
                  >
                    {secondaryAction.label}
                  </button>
                  <button
                    type="button"
                    onClick={primaryAction.onClick}
                    className="flex min-h-[44px] items-center justify-center rounded-xl bg-[#20C95A] px-3 py-2.5 text-sm font-bold text-[#091E12] shadow-sm active:scale-[0.98]"
                  >
                    {primaryAction.label}
                  </button>
                </div>
              </div>
            </section>

            {/* Compact Live Map */}
            <section aria-labelledby="home-map-heading" className="space-y-2.5">
              <div className="flex items-center justify-between gap-2 px-0.5">
                <h2
                  id="home-map-heading"
                  className="text-lg font-bold tracking-tight text-[var(--ink-primary)]"
                >
                  Live store map
                </h2>
                <button
                  type="button"
                  onClick={() => setActiveTab('map')}
                  className="inline-flex items-center gap-1 rounded-lg px-2 py-1 text-xs font-semibold text-[var(--ink-primary)]"
                >
                  <span>Full map</span>
                  <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
                </button>
              </div>

              <LiveQueueMap
                store={settings.store}
                waiting={leaderboard.waiting}
                returning={leaderboard.returning}
                selfLat={localState.lastLat}
                selfLng={localState.lastLng}
                hasGpsFix={hasGpsFix}
                isDark={isDark}
                cartoApiKey={settings.cartoApiKey}
                focusTarget={focusTarget}
                onSelectRider={handleSelectRiderFromMap}
                heightClassName="h-[220px]"
              />
            </section>

            <LayoutGroup>
              {waitingSection(false, true)}
              {returningSection(false)}
            </LayoutGroup>
          </>
        )}

        {activeTab === 'queue' && (
          <LayoutGroup>
            <div className="flex items-center justify-between gap-3 rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-4 py-3 shadow-sm">
              <div className="min-w-0">
                <p className="truncate text-sm font-bold text-[var(--ink-primary)]">
                  {leaderboard.selfPosition.headline}
                </p>
                <p className="truncate text-xs text-[var(--ink-muted)]">
                  {settings.store.storeName} · Tap any rider to view on map
                </p>
              </div>
              <button
                type="button"
                onClick={primaryAction.onClick}
                className="shrink-0 rounded-xl bg-[#20C95A] px-3.5 py-2 text-xs font-bold text-[#091E12]"
              >
                {primaryAction.label}
              </button>
            </div>

            {waitingSection(true, false)}
            {returningSection(true)}
          </LayoutGroup>
        )}

        {activeTab === 'map' && (
          <div className="space-y-3">
            <div className="flex items-center justify-between gap-2 px-0.5">
              <div>
                <h1 className="text-lg font-bold text-[var(--ink-primary)]">
                  {settings.store.storeName}
                </h1>
                <p className="text-xs text-[var(--ink-muted)]">
                  200m auto-queue ring · {leaderboard.waiting.length} waiting ·{' '}
                  {leaderboard.returning.length} returning
                </p>
              </div>
              <button
                type="button"
                onClick={() => setActiveTab('queue')}
                className="rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2 text-xs font-semibold text-[var(--ink-primary)]"
              >
                Queue List
              </button>
            </div>

            <LiveQueueMap
              store={settings.store}
              waiting={leaderboard.waiting}
              returning={leaderboard.returning}
              selfLat={localState.lastLat}
              selfLng={localState.lastLng}
              hasGpsFix={hasGpsFix}
              isDark={isDark}
              cartoApiKey={settings.cartoApiKey}
              focusTarget={focusTarget}
              onSelectRider={handleSelectRiderFromMap}
              heightClassName="h-[min(60dvh,460px)]"
            />

            {selectedRiderSummary ? (
              <div className="flex items-center justify-between gap-3 rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-3.5 shadow-sm">
                <div className="min-w-0">
                  <p className="truncate text-sm font-bold text-[var(--ink-primary)]">
                    {selectedRiderSummary.name}
                  </p>
                  <p className="text-xs text-[var(--ink-muted)]">{selectedRiderSummary.meta}</p>
                </div>
                <span className="shrink-0 rounded-full bg-[#1C1D21] px-3 py-1 text-xs font-bold text-white dark:bg-white dark:text-[#111827]">
                  {selectedRiderSummary.badge}
                </span>
              </div>
            ) : (
              <div className="flex items-center justify-between gap-3 rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-3.5 shadow-sm">
                <div className="flex items-center gap-2 text-xs font-medium text-[var(--ink-muted)]">
                  <Bike className="h-4 w-4 text-[var(--ink-primary)]" aria-hidden="true" />
                  <span>Tap a rider pin or open Queue to locate someone</span>
                </div>
                <span className="text-xs font-bold text-[var(--ink-primary)]">
                  {hasGpsFix ? localState.distanceFormatted : '—'}
                </span>
              </div>
            )}
          </div>
        )}
      </main>

      {/* Bottom Navigation matching Blinkit Partner 4-tab bar */}
      <nav
        aria-label="Primary"
        className="fixed inset-x-0 bottom-0 z-30 border-t border-[var(--border-subtle)] bg-[var(--bg-surface)]/95 backdrop-blur safe-bottom"
      >
        <div className="mx-auto grid max-w-2xl grid-cols-4">
          <button
            type="button"
            aria-current={activeTab === 'home' ? 'page' : undefined}
            onClick={() => setActiveTab('home')}
            className={`relative flex min-h-[54px] flex-col items-center justify-center gap-1 text-xs ${
              activeTab === 'home'
                ? 'font-bold text-[var(--ink-primary)]'
                : 'font-medium text-[var(--ink-muted)]'
            }`}
          >
            {activeTab === 'home' && (
              <span
                aria-hidden="true"
                className="absolute top-0 h-[3px] w-8 rounded-b-full bg-[var(--ink-primary)]"
              />
            )}
            <Home
              className="h-5 w-5"
              strokeWidth={activeTab === 'home' ? 2.4 : 1.8}
              aria-hidden="true"
            />
            <span>Home</span>
          </button>

          <button
            type="button"
            aria-current={activeTab === 'queue' ? 'page' : undefined}
            onClick={() => setActiveTab('queue')}
            className={`relative flex min-h-[54px] flex-col items-center justify-center gap-1 text-xs ${
              activeTab === 'queue'
                ? 'font-bold text-[var(--ink-primary)]'
                : 'font-medium text-[var(--ink-muted)]'
            }`}
          >
            {activeTab === 'queue' && (
              <span
                aria-hidden="true"
                className="absolute top-0 h-[3px] w-8 rounded-b-full bg-[var(--ink-primary)]"
              />
            )}
            <span className="relative">
              <Users
                className="h-5 w-5"
                strokeWidth={activeTab === 'queue' ? 2.4 : 1.8}
                aria-hidden="true"
              />
              {totalActive > 0 && (
                <span className="absolute -right-2.5 -top-1 rounded-full bg-[#20C95A] px-1 text-[10px] font-bold leading-tight text-[#091E12]">
                  {totalActive}
                </span>
              )}
            </span>
            <span>Queue</span>
          </button>

          <button
            type="button"
            aria-current={activeTab === 'map' ? 'page' : undefined}
            onClick={() => setActiveTab('map')}
            className={`relative flex min-h-[54px] flex-col items-center justify-center gap-1 text-xs ${
              activeTab === 'map'
                ? 'font-bold text-[var(--ink-primary)]'
                : 'font-medium text-[var(--ink-muted)]'
            }`}
          >
            {activeTab === 'map' && (
              <span
                aria-hidden="true"
                className="absolute top-0 h-[3px] w-8 rounded-b-full bg-[var(--ink-primary)]"
              />
            )}
            <MapPin
              className="h-5 w-5"
              strokeWidth={activeTab === 'map' ? 2.4 : 1.8}
              aria-hidden="true"
            />
            <span>Map</span>
          </button>

          <button
            type="button"
            onClick={() => setSettingsOpen(true)}
            className="relative flex min-h-[54px] flex-col items-center justify-center gap-1 text-xs font-medium text-[var(--ink-muted)]"
          >
            <SlidersHorizontal className="h-5 w-5" strokeWidth={1.8} aria-hidden="true" />
            <span>Settings</span>
          </button>
        </div>
      </nav>

      <SettingsModal
        open={settingsOpen}
        appState={appState}
        themePreference={themePref}
        onChangeTheme={applyThemePreference}
        onClose={handleCloseSettings}
      />
    </div>
  );
}
