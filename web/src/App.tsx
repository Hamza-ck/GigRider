import { useCallback, useEffect, useRef, useState } from 'react';
import { AnimatePresence, LayoutGroup, motion } from 'framer-motion';
import {
  Bike,
  LogOut,
  MapPin,
  MoreHorizontal,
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
import type { ConnectionState, RiderAppState, ThemePreference } from './types';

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
      return { label: 'LIVE · RT', dotCls: 'bg-emerald-600' };
    case 'POLLING_FALLBACK':
      return { label: 'LIVE · SYNC', dotCls: 'bg-emerald-600' };
    case 'CONNECTING':
      return { label: 'CONNECTING', dotCls: 'bg-amber-600' };
    case 'UNCONFIGURED':
      return { label: 'SETUP NEEDED', dotCls: 'bg-red-600' };
  }
}

export function App() {
  const [appState, setAppState] = useState<RiderAppState>(() => readInitialState());
  const [themePref, setThemePref] = useState<ThemePreference>(() => readThemePreference());
  const [isDark, setIsDark] = useState<boolean>(() => resolveIsDark(readThemePreference()));
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [selectedRiderId, setSelectedRiderId] = useState<string | null>(null);
  const [focusTarget, setFocusTarget] = useState<{ lat: number; lng: number; seq: number } | null>(null);
  const overflowPopoverRef = useRef<HTMLDivElement | null>(null);

  // Conditionally load Popover API polyfill only when native support is absent
  useEffect(() => {
    if (!Object.prototype.hasOwnProperty.call(HTMLElement.prototype, 'popover')) {
      import('@oddbird/popover-polyfill').catch(() => {});
    }
  }, []);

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

  const { leaderboard, settings, localState } = appState;
  const connBadge = connectionBadgeInfo(appState.connectionState);
  const hasGpsFix = localState.lastUpdatedAtMs > 0;
  const selfStatus = leaderboard.selfPosition.status;

  const closeOverflow = () => {
    const el = overflowPopoverRef.current as (HTMLDivElement & { hidePopover?: () => void }) | null;
    try {
      el?.hidePopover?.();
    } catch {
      // Ignore if already closed
    }
  };

  const primaryAction = (() => {
    if (!appState.isTrackingServiceRunning || selfStatus === 'OFFLINE') {
      return {
        label: 'Start GPS',
        onClick: () => bridge.startGps(),
        icon: <Play className="h-4 w-4" aria-hidden="true" />,
      };
    }
    if (selfStatus === 'WAITING') {
      return {
        label: 'Got Order',
        onClick: () => bridge.markOutOnDelivery(),
        icon: <Bike className="h-4 w-4" aria-hidden="true" />,
      };
    }
    if (selfStatus === 'ON_DELIVERY') {
      return {
        label: 'Heading Back',
        onClick: () => bridge.markHeadingBack(),
        icon: <Navigation className="h-4 w-4" aria-hidden="true" />,
      };
    }
    return null;
  })();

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
      <header className="sticky top-0 z-30 border-b border-[var(--border-subtle)] bg-[var(--bg-surface)]/95 px-4 pb-1.5 pt-[max(6px,env(safe-area-inset-top,0px))] backdrop-blur">
        <div className="mx-auto flex h-11 max-w-2xl items-center justify-between gap-3">
          <div className="flex min-w-0 flex-1 items-center gap-2">
            <h1 className="min-w-0 truncate text-lg font-bold tracking-tight text-[var(--ink-primary)]">
              {settings.store.storeName}
            </h1>
            <span
              role="img"
              aria-label={connBadge.label}
              title={connBadge.label}
              className={`h-2.5 w-2.5 shrink-0 rounded-full ${connBadge.dotCls}`}
            />
          </div>

          <div className="flex shrink-0 items-center gap-1.5">
            <button
              type="button"
              onClick={() => bridge.refreshNow()}
              aria-label="Refresh live queue"
              className="flex h-11 w-11 items-center justify-center rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] text-[var(--ink-primary)] active:scale-95"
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
              className="flex h-11 w-11 items-center justify-center rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] text-[var(--ink-primary)] active:scale-95"
            >
              <Settings className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto flex max-w-2xl flex-col gap-3 px-4 pt-3">
        <AnimatePresence>
          {appState.statusBanner && (
            <motion.div
              key="status-banner"
              initial={{ opacity: 0, y: -8 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -8 }}
              role="status"
              aria-live="polite"
              className="flex items-center justify-between gap-3 rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-4 py-2.5 text-xs font-semibold text-[var(--ink-primary)]"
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
              className="rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-4 py-2.5 text-xs font-semibold text-red-600 dark:text-red-400"
            >
              {appState.syncError}
            </motion.div>
          )}
        </AnimatePresence>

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
        />

        <section
          aria-label="Your live queue status"
          className="relative rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-4 shadow-sm"
        >
          <div className="flex items-start justify-between gap-3">
            <div className="min-w-0 flex-1 space-y-1">
              <h2 className="text-lg font-black tracking-tight text-[var(--ink-primary)]">
                {leaderboard.selfPosition.headline}
              </h2>
              <p className="truncate text-xs font-medium text-[var(--ink-muted)]">
                {leaderboard.selfPosition.subline}
              </p>
            </div>

            <div className="shrink-0">
              <button
                type="button"
                {...({ popovertarget: 'hero-actions-panel' } as Record<string, string>)}
                aria-label="More queue and GPS actions"
                className="flex h-11 w-11 items-center justify-center rounded-xl bg-[var(--bg-elevated)] text-[var(--ink-muted)] active:scale-95"
              >
                <MoreHorizontal className="h-5 w-5" aria-hidden="true" />
              </button>
              <div
                id="hero-actions-panel"
                ref={overflowPopoverRef}
                {...({ popover: 'auto' } as Record<string, string>)}
                className="anchored-overflow-panel min-w-[11.5rem] rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-1.5 shadow-xl"
              >
                <div className="flex flex-col gap-1">
                  <button
                    type="button"
                    onClick={() => {
                      closeOverflow();
                      if (appState.isTrackingServiceRunning) {
                        bridge.stopGps();
                      } else {
                        bridge.startGps();
                      }
                    }}
                    className="flex w-full items-center gap-2 rounded-xl px-3 py-2.5 text-left text-xs font-semibold text-[var(--ink-primary)] hover:bg-[var(--bg-elevated)]"
                  >
                    {appState.isTrackingServiceRunning ? (
                      <>
                        <Pause className="h-4 w-4 text-[var(--ink-muted)]" aria-hidden="true" />
                        GPS Pause
                      </>
                    ) : (
                      <>
                        <Play className="h-4 w-4 text-emerald-700 dark:text-emerald-400" aria-hidden="true" />
                        Start GPS
                      </>
                    )}
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      closeOverflow();
                      bridge.leaveQueue();
                    }}
                    disabled={selfStatus === 'OFFLINE'}
                    className="flex w-full items-center gap-2 rounded-xl px-3 py-2.5 text-left text-xs font-semibold text-red-600 hover:bg-[var(--bg-elevated)] disabled:opacity-40 dark:text-red-400"
                  >
                    <LogOut className="h-4 w-4" aria-hidden="true" />
                    Leave queue
                  </button>
                </div>
              </div>
            </div>
          </div>

          <div className="mt-3 grid grid-cols-2 gap-3 rounded-xl bg-[var(--bg-elevated)] p-3 text-center">
            <div>
              <div className="text-xs font-semibold text-[var(--ink-muted)]">Distance</div>
              <div className="mt-0.5 inline-flex items-center gap-1 text-sm font-bold text-[var(--ink-primary)]">
                <MapPin className="h-3.5 w-3.5 text-emerald-700 dark:text-emerald-400" aria-hidden="true" />
                {hasGpsFix ? localState.distanceFormatted : 'Waiting fix'}
              </div>
            </div>
            <div>
              <div className="text-xs font-semibold text-[var(--ink-muted)]">ETA</div>
              <div
                className={`mt-0.5 inline-flex items-center gap-1 text-sm font-black ${
                  selfStatus === 'RETURNING'
                    ? 'text-amber-700 dark:text-amber-400'
                    : 'text-[var(--ink-primary)]'
                }`}
              >
                <Navigation className="h-3.5 w-3.5 text-[var(--ink-muted)]" aria-hidden="true" />
                {hasGpsFix ? localState.etaFormatted : '—'}
              </div>
            </div>
          </div>

          {primaryAction && (
            <button
              type="button"
              onClick={primaryAction.onClick}
              className="mt-3 flex w-full items-center justify-center gap-2 rounded-xl bg-emerald-700 px-4 py-3 text-sm font-bold text-white shadow-sm transition active:scale-[0.98]"
            >
              {primaryAction.icon}
              {primaryAction.label}
            </button>
          )}
        </section>

        <LayoutGroup>
          <section aria-labelledby="waiting-heading" className="space-y-2.5">
            <h2
              id="waiting-heading"
              className="inline-flex items-center gap-2 px-1 text-xs font-bold uppercase tracking-wider text-[var(--ink-primary)]"
            >
              <Store className="h-4 w-4 text-emerald-700 dark:text-emerald-400" aria-hidden="true" />
              <span>At store</span>
              <span className="rounded-full bg-emerald-500/15 px-2 py-0.5 text-xs font-bold text-emerald-700 dark:text-emerald-400">
                {leaderboard.waiting.length}
              </span>
            </h2>

            {leaderboard.waiting.length === 0 ? (
              <p className="px-1 text-xs font-medium text-[var(--ink-muted)]">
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
                      onSelect={() => focusRider(item.riderId, item.lat, item.lng)}
                    />
                  ))}
                </AnimatePresence>
              </ol>
            )}
          </section>

          <section aria-labelledby="returning-heading" className="space-y-2.5 pb-4">
            <h2
              id="returning-heading"
              className="inline-flex items-center gap-2 px-1 text-xs font-bold uppercase tracking-wider text-[var(--ink-primary)]"
            >
              <Bike className="h-4 w-4 text-[var(--ink-muted)]" aria-hidden="true" />
              <span>Returning</span>
              <span className="rounded-full bg-[var(--bg-elevated)] px-2 py-0.5 text-xs font-bold text-[var(--ink-primary)]">
                {leaderboard.returning.length}
              </span>
            </h2>

            {leaderboard.returning.length === 0 ? (
              <p className="px-1 text-xs font-medium text-[var(--ink-muted)]">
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
