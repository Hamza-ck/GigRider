import { useEffect, useRef, useState } from 'react';
import { X } from 'lucide-react';
import { bridge } from '../bridge';
import type { RiderAppState, ThemePreference } from '../types';

interface SettingsModalProps {
  open: boolean;
  appState: RiderAppState;
  themePreference: ThemePreference;
  onChangeTheme: (pref: ThemePreference) => void;
  onClose: () => void;
}

export function SettingsModal({
  open,
  appState,
  themePreference,
  onChangeTheme,
  onClose,
}: SettingsModalProps) {
  const dialogRef = useRef<HTMLDialogElement | null>(null);
  const { settings, permissions } = appState;

  const [riderName, setRiderName] = useState(settings.riderName);
  const [bikeTag, setBikeTag] = useState(settings.bikeTag);
  const [storeName, setStoreName] = useState(settings.store.storeName);
  const [storeId, setStoreId] = useState(settings.store.storeId);
  const [storeLat, setStoreLat] = useState(String(settings.store.lat));
  const [storeLng, setStoreLng] = useState(String(settings.store.lng));
  const [supabaseUrl, setSupabaseUrl] = useState(settings.supabaseUrl);
  const [supabaseKey, setSupabaseKey] = useState(settings.supabaseAnonKey);
  const [cartoKey, setCartoKey] = useState(settings.cartoApiKey);
  const [floatingOverlay, setFloatingOverlay] = useState(settings.floatingOverlayEnabled);

  useEffect(() => {
    if (open) {
      setRiderName(settings.riderName);
      setBikeTag(settings.bikeTag);
      setStoreName(settings.store.storeName);
      setStoreId(settings.store.storeId);
      setStoreLat(String(settings.store.lat));
      setStoreLng(String(settings.store.lng));
      setSupabaseUrl(settings.supabaseUrl);
      setSupabaseKey(settings.supabaseAnonKey);
      setCartoKey(settings.cartoApiKey);
      setFloatingOverlay(settings.floatingOverlayEnabled);
    }
  }, [open, settings]);

  // Conditionally load switch polyfill only when native <input switch> is absent
  useEffect(() => {
    if (!('switch' in HTMLInputElement.prototype)) {
      import('input-switch-polyfill').catch(() => {});
    }
  }, []);

  // Native <dialog> modal lifecycle + closedby fallback
  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    if (open && !dialog.open) {
      dialog.showModal();
    } else if (!open && dialog.open) {
      dialog.close();
    }
  }, [open]);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    const handleClose = () => {
      dialog.returnValue = '';
      onClose();
    };
    dialog.addEventListener('close', handleClose);

    // Fallback for WebViews/browsers without <dialog closedby="any">
    let cleanupOutside: (() => void) | undefined;
    if (!('closedBy' in HTMLDialogElement.prototype)) {
      const outside = (e: PointerEvent) => {
        const r = dialog.getBoundingClientRect();
        return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
      };
      let pressedOutside = false;
      const onDown = (e: PointerEvent) => {
        pressedOutside = outside(e);
      };
      const onUp = (e: PointerEvent) => {
        if (pressedOutside && outside(e)) dialog.close();
      };
      dialog.addEventListener('pointerdown', onDown);
      dialog.addEventListener('pointerup', onUp);
      cleanupOutside = () => {
        dialog.removeEventListener('pointerdown', onDown);
        dialog.removeEventListener('pointerup', onUp);
      };
    }

    return () => {
      dialog.removeEventListener('close', handleClose);
      cleanupOutside?.();
    };
  }, [onClose]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const parsedLat = Number.parseFloat(storeLat);
    const parsedLng = Number.parseFloat(storeLng);

    bridge.saveSettings({
      riderName: riderName.trim() || settings.riderName,
      bikeTag: bikeTag.trim(),
      supabaseUrl: supabaseUrl.trim(),
      supabaseAnonKey: supabaseKey.trim(),
      cartoApiKey: cartoKey.trim(),
      floatingOverlayEnabled: floatingOverlay,
      store: {
        storeId: storeId.trim() || settings.store.storeId,
        storeName: storeName.trim() || settings.store.storeName,
        lat: Number.isFinite(parsedLat) ? parsedLat : settings.store.lat,
        lng: Number.isFinite(parsedLng) ? parsedLng : settings.store.lng,
      },
    });
    dialogRef.current?.close();
  };

  return (
    <dialog
      ref={dialogRef}
      {...({ closedby: 'any' } as Record<string, string>)}
      aria-labelledby="settings-modal-title"
      className="m-auto w-[min(94vw,28rem)] max-h-[88dvh] overflow-y-auto rounded-3xl p-0 shadow-2xl"
    >
      <form onSubmit={handleSubmit} className="flex flex-col gap-4 p-5">
        <div className="flex items-center justify-between gap-3">
          <h1 id="settings-modal-title" className="text-lg font-black text-[var(--ink-primary)]">
            Rider &amp; Store Settings
          </h1>
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            aria-label="Close settings"
            className="flex items-center justify-center rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-2 text-[var(--ink-primary)]"
          >
            <X className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>

        {/* Appearance tri-state selector (dark-mode-toggle guidance) */}
        <fieldset className="space-y-1.5">
          <legend className="text-xs font-bold uppercase tracking-wide text-[var(--ink-muted)]">
            Appearance
          </legend>
          <div className="grid grid-cols-3 gap-2">
            {(['system', 'light', 'dark'] as ThemePreference[]).map((opt) => (
              <button
                key={opt}
                type="button"
                aria-pressed={themePreference === opt}
                onClick={() => onChangeTheme(opt)}
                className={`rounded-xl border px-3 py-2 text-xs font-bold capitalize ${
                  themePreference === opt
                    ? 'border-yellow-400 bg-yellow-400/20 text-[var(--ink-primary)]'
                    : 'border-[var(--border-subtle)] bg-[var(--bg-elevated)] text-[var(--ink-muted)]'
                }`}
              >
                {opt}
              </button>
            ))}
          </div>
        </fieldset>

        <div className="space-y-3">
          <div>
            <label htmlFor="rider-name-input" className="mb-1 block text-xs font-bold text-[var(--ink-muted)]">
              Rider Name
            </label>
            <input
              id="rider-name-input"
              type="text"
              required
              autoFocus
              value={riderName}
              onChange={(e) => setRiderName(e.target.value)}
              className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2.5 text-sm font-semibold text-[var(--ink-primary)]"
            />
          </div>

          <div>
            <label htmlFor="bike-tag-input" className="mb-1 block text-xs font-bold text-[var(--ink-muted)]">
              Bike / Tag (optional)
            </label>
            <input
              id="bike-tag-input"
              type="text"
              value={bikeTag}
              onChange={(e) => setBikeTag(e.target.value)}
              placeholder="e.g. WB-02"
              className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2.5 text-sm font-semibold text-[var(--ink-primary)]"
            />
          </div>
        </div>

        <div className="space-y-3 border-t border-[var(--border-subtle)] pt-3">
          <div className="text-xs font-bold uppercase tracking-wide text-[var(--ink-muted)]">
            Store Auto-Queue Geofence (200m)
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label htmlFor="store-name-input" className="mb-1 block text-xs font-bold text-[var(--ink-muted)]">
                Store Name
              </label>
              <input
                id="store-name-input"
                type="text"
                required
                value={storeName}
                onChange={(e) => setStoreName(e.target.value)}
                className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2 text-sm text-[var(--ink-primary)]"
              />
            </div>
            <div>
              <label htmlFor="store-id-input" className="mb-1 block text-xs font-bold text-[var(--ink-muted)]">
                Store ID
              </label>
              <input
                id="store-id-input"
                type="text"
                required
                value={storeId}
                onChange={(e) => setStoreId(e.target.value)}
                className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2 text-sm text-[var(--ink-primary)]"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-2">
            <div>
              <label htmlFor="store-lat-input" className="mb-1 block text-xs font-bold text-[var(--ink-muted)]">
                Store Latitude
              </label>
              <input
                id="store-lat-input"
                type="text"
                inputMode="decimal"
                value={storeLat}
                onChange={(e) => setStoreLat(e.target.value)}
                className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
              />
            </div>
            <div>
              <label htmlFor="store-lng-input" className="mb-1 block text-xs font-bold text-[var(--ink-muted)]">
                Store Longitude
              </label>
              <input
                id="store-lng-input"
                type="text"
                inputMode="decimal"
                value={storeLng}
                onChange={(e) => setStoreLng(e.target.value)}
                className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
              />
            </div>
          </div>
        </div>

        <div className="space-y-3 border-t border-[var(--border-subtle)] pt-3">
          <div className="text-xs font-bold uppercase tracking-wide text-[var(--ink-muted)]">
            Live Supabase Sync
          </div>
          <div>
            <label htmlFor="supabase-url-input" className="mb-1 block text-xs font-bold text-[var(--ink-muted)]">
              Project URL
            </label>
            <input
              id="supabase-url-input"
              type="url"
              value={supabaseUrl}
              onChange={(e) => setSupabaseUrl(e.target.value)}
              className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
            />
          </div>
          <div>
            <label htmlFor="supabase-key-input" className="mb-1 block text-xs font-bold text-[var(--ink-muted)]">
              Publishable / Anon Key
            </label>
            <input
              id="supabase-key-input"
              type="text"
              value={supabaseKey}
              onChange={(e) => setSupabaseKey(e.target.value)}
              className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
            />
          </div>
          <div>
            <label htmlFor="carto-key-input" className="mb-1 block text-xs font-bold text-[var(--ink-muted)]">
              CARTO Basemap Key (optional)
            </label>
            <input
              id="carto-key-input"
              type="text"
              value={cartoKey}
              onChange={(e) => setCartoKey(e.target.value)}
              placeholder="Leave blank to use watermark-free Esri tiles"
              className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
            />
          </div>

          <div className="flex items-center justify-between gap-3 rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3">
            <div className="min-w-0 flex-1">
              <label
                htmlFor="floating-pill-switch"
                className="block text-sm font-bold text-[var(--ink-primary)]"
              >
                Floating Queue Pill
              </label>
              <p id="floating-pill-hint" className="text-xs text-[var(--ink-muted)]">
                {permissions.hasOverlayPermission
                  ? 'Displays live rank & ETA over other apps'
                  : 'Requires Display Over Other Apps permission'}
              </p>
            </div>
            <input
              id="floating-pill-switch"
              type="checkbox"
              {...({ switch: '' } as Record<string, string>)}
              aria-describedby="floating-pill-hint"
              checked={floatingOverlay}
              onChange={(e) => {
                const next = e.target.checked;
                setFloatingOverlay(next);
                if (next && !permissions.hasOverlayPermission) {
                  bridge.requestOverlayPermission();
                }
              }}
            />
          </div>
        </div>

        <div className="flex items-center justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            className="rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-4 py-2.5 text-sm font-bold text-[var(--ink-primary)]"
          >
            Cancel
          </button>
          <button
            type="submit"
            className="rounded-xl bg-emerald-600 px-5 py-2.5 text-sm font-extrabold text-white shadow-sm"
          >
            Save
          </button>
        </div>
      </form>
    </dialog>
  );
}
