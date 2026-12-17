import { useEffect, useRef, useState } from 'react';
import { ChevronDown, X } from 'lucide-react';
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
  const advancedRef = useRef<HTMLDetailsElement | null>(null);
  const riderNameInputRef = useRef<HTMLInputElement | null>(null);
  const supabaseUrlInputRef = useRef<HTMLInputElement | null>(null);
  const wasOpenRef = useRef(false);
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;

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
  const [formError, setFormError] = useState<string | null>(null);

  // Sync draft form values only on closed -> open transition so 1s bridge ticks never overwrite typing
  useEffect(() => {
    const justOpened = open && !wasOpenRef.current;
    wasOpenRef.current = open;
    if (!justOpened) return;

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
    setFormError(null);
    if (advancedRef.current) {
      advancedRef.current.open = false;
    }
  }, [open, settings]);

  // Native <dialog> modal lifecycle
  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    if (open && !dialog.open) {
      try {
        dialog.showModal();
      } catch {
        // Ignore if WebView already considers dialog modal
      }
    } else if (!open && dialog.open) {
      dialog.close();
    }
  }, [open]);

  // Dialog close and outside-backdrop dismiss fallback
  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    const handleClose = () => {
      dialog.returnValue = '';
      onCloseRef.current();
    };
    dialog.addEventListener('close', handleClose);

    let cleanupOutside: (() => void) | undefined;
    if (!('closedBy' in HTMLDialogElement.prototype)) {
      const outside = (e: PointerEvent) => {
        const r = dialog.getBoundingClientRect();
        return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
      };
      let pressedOutside = false;
      const onDown = (e: PointerEvent) => {
        pressedOutside = e.target === dialog && outside(e);
      };
      const onUp = (e: PointerEvent) => {
        if (pressedOutside && e.target === dialog && outside(e)) {
          dialog.close();
        }
        pressedOutside = false;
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
  }, []);

  const closeModal = () => {
    const dialog = dialogRef.current;
    if (dialog?.open) {
      dialog.close();
    } else {
      onCloseRef.current();
    }
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmedName = riderName.trim();
    if (!trimmedName) {
      setFormError('Enter a rider name');
      riderNameInputRef.current?.focus();
      return;
    }

    const trimmedUrl = supabaseUrl.trim();
    if (trimmedUrl && !/^https?:\/\/\S+/i.test(trimmedUrl)) {
      if (advancedRef.current) advancedRef.current.open = true;
      setFormError('Supabase URL must start with http:// or https://');
      supabaseUrlInputRef.current?.focus();
      return;
    }

    const parsedLat = Number.parseFloat(storeLat);
    const parsedLng = Number.parseFloat(storeLng);
    if (
      !Number.isFinite(parsedLat) ||
      parsedLat < -90 ||
      parsedLat > 90 ||
      !Number.isFinite(parsedLng) ||
      parsedLng < -180 ||
      parsedLng > 180
    ) {
      if (advancedRef.current) advancedRef.current.open = true;
      setFormError('Enter valid store latitude and longitude');
      return;
    }

    setFormError(null);
    bridge.saveSettings({
      riderName: trimmedName,
      bikeTag: bikeTag.trim(),
      supabaseUrl: trimmedUrl,
      supabaseAnonKey: supabaseKey.trim(),
      cartoApiKey: cartoKey.trim(),
      floatingOverlayEnabled: floatingOverlay,
      store: {
        storeId: storeId.trim() || settings.store.storeId,
        storeName: storeName.trim() || settings.store.storeName,
        lat: parsedLat,
        lng: parsedLng,
      },
    });
    closeModal();
  };

  return (
    <dialog
      ref={dialogRef}
      {...({ closedby: 'any' } as Record<string, string>)}
      aria-labelledby="settings-modal-title"
      className="fixed inset-x-0 bottom-0 top-auto m-0 w-full max-w-none max-h-[88dvh] overflow-hidden rounded-t-2xl rounded-b-none p-0 shadow-2xl sm:inset-auto sm:m-auto sm:w-[min(94vw,28rem)] sm:max-w-[28rem] sm:rounded-2xl"
    >
      <form noValidate onSubmit={handleSubmit} className="flex max-h-[88dvh] min-h-0 flex-col">
        <div className="min-h-0 flex-1 space-y-3 overflow-y-auto overscroll-contain px-4 pb-4 pt-4">
          <div className="flex items-center justify-between gap-3">
            <h1 id="settings-modal-title" className="text-lg font-bold text-[var(--ink-primary)]">
              Settings
            </h1>
            <button
              type="button"
              onClick={closeModal}
              aria-label="Close settings"
              className="flex h-11 w-11 items-center justify-center rounded-xl bg-[var(--bg-elevated)] text-[var(--ink-primary)]"
            >
              <X className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>

          {formError && (
            <p
              role="alert"
              className="rounded-xl border border-red-500/30 bg-red-500/10 px-3 py-2 text-xs font-semibold text-red-600 dark:text-red-400"
            >
              {formError}
            </p>
          )}

          <div className="space-y-3">
            <div>
              <label htmlFor="rider-name-input" className="mb-1 block text-xs font-semibold text-[var(--ink-muted)]">
                Rider Name
              </label>
              <input
                ref={riderNameInputRef}
                id="rider-name-input"
                type="text"
                value={riderName}
                onChange={(e) => {
                  setRiderName(e.target.value);
                  if (formError) setFormError(null);
                }}
                className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2.5 text-sm font-medium text-[var(--ink-primary)]"
              />
            </div>

            <div>
              <label htmlFor="bike-tag-input" className="mb-1 block text-xs font-semibold text-[var(--ink-muted)]">
                Bike Tag (optional)
              </label>
              <input
                id="bike-tag-input"
                type="text"
                value={bikeTag}
                onChange={(e) => setBikeTag(e.target.value)}
                placeholder="e.g. WB-02"
                className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2.5 text-sm font-medium text-[var(--ink-primary)]"
              />
            </div>
          </div>

          <fieldset className="space-y-1.5">
            <legend className="text-xs font-semibold uppercase tracking-wide text-[var(--ink-muted)]">
              Appearance
            </legend>
            <div className="grid grid-cols-3 gap-2">
              {(['system', 'light', 'dark'] as ThemePreference[]).map((opt) => (
                <button
                  key={opt}
                  type="button"
                  aria-pressed={themePreference === opt}
                  onClick={() => onChangeTheme(opt)}
                  className={`rounded-xl border px-3 py-2.5 text-xs font-semibold capitalize ${
                    themePreference === opt
                      ? 'border-emerald-700 bg-emerald-500/15 text-emerald-700 dark:border-emerald-400 dark:text-emerald-400'
                      : 'border-[var(--border-subtle)] bg-[var(--bg-elevated)] text-[var(--ink-muted)]'
                  }`}
                >
                  {opt}
                </button>
              ))}
            </div>
          </fieldset>

          <label
            htmlFor="floating-pill-switch"
            className="flex cursor-pointer items-center justify-between gap-3 rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3.5"
          >
            <div className="min-w-0 flex-1">
              <span className="block text-sm font-semibold text-[var(--ink-primary)]">
                Floating Queue Pill
              </span>
              <p id="floating-pill-hint" className="text-xs text-[var(--ink-muted)]">
                {permissions.hasOverlayPermission
                  ? 'Displays live rank & ETA over other apps'
                  : 'Requires Display Over Other Apps permission'}
              </p>
            </div>
            <span className="relative inline-flex h-11 w-14 shrink-0 items-center justify-end">
              <input
                id="floating-pill-switch"
                type="checkbox"
                role="switch"
                aria-describedby="floating-pill-hint"
                checked={floatingOverlay}
                onChange={(e) => {
                  const next = e.target.checked;
                  setFloatingOverlay(next);
                  if (next && !permissions.hasOverlayPermission) {
                    bridge.requestOverlayPermission();
                  }
                }}
                className="peer sr-only"
              />
              <span
                aria-hidden="true"
                className="relative h-7 w-12 rounded-full border border-[var(--border-subtle)] bg-[var(--bg-surface)] transition-colors peer-checked:border-emerald-700 peer-checked:bg-emerald-700 peer-focus-visible:outline peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-[var(--accent-color)]"
              >
                <span
                  className={`absolute left-[3px] top-[3px] h-5 w-5 rounded-full shadow-sm transition-transform ${
                    floatingOverlay
                      ? 'translate-x-5 bg-white'
                      : 'translate-x-0 bg-[var(--ink-muted)]'
                  }`}
                />
              </span>
            </span>
          </label>

          <details
            ref={advancedRef}
            className="group rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)]/60 px-3.5 py-1"
          >
            <summary className="flex min-h-[44px] cursor-pointer list-none items-center justify-between text-xs font-bold uppercase tracking-wide text-[var(--ink-muted)]">
              <span>Advanced</span>
              <ChevronDown
                className="h-4 w-4 transition-transform group-open:rotate-180"
                aria-hidden="true"
              />
            </summary>

            <div className="space-y-3 pb-3 pt-2">
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label htmlFor="store-name-input" className="mb-1 block text-xs font-semibold text-[var(--ink-muted)]">
                    Store Name
                  </label>
                  <input
                    id="store-name-input"
                    type="text"
                    value={storeName}
                    onChange={(e) => setStoreName(e.target.value)}
                    className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2 text-sm text-[var(--ink-primary)]"
                  />
                </div>
                <div>
                  <label htmlFor="store-id-input" className="mb-1 block text-xs font-semibold text-[var(--ink-muted)]">
                    Store ID
                  </label>
                  <input
                    id="store-id-input"
                    type="text"
                    value={storeId}
                    onChange={(e) => setStoreId(e.target.value)}
                    className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2 text-sm text-[var(--ink-primary)]"
                  />
                </div>
              </div>

              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label htmlFor="store-lat-input" className="mb-1 block text-xs font-semibold text-[var(--ink-muted)]">
                    Store Latitude
                  </label>
                  <input
                    id="store-lat-input"
                    type="text"
                    inputMode="decimal"
                    value={storeLat}
                    onChange={(e) => setStoreLat(e.target.value)}
                    className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
                  />
                </div>
                <div>
                  <label htmlFor="store-lng-input" className="mb-1 block text-xs font-semibold text-[var(--ink-muted)]">
                    Store Longitude
                  </label>
                  <input
                    id="store-lng-input"
                    type="text"
                    inputMode="decimal"
                    value={storeLng}
                    onChange={(e) => setStoreLng(e.target.value)}
                    className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
                  />
                </div>
              </div>

              <div>
                <label htmlFor="supabase-url-input" className="mb-1 block text-xs font-semibold text-[var(--ink-muted)]">
                  Supabase URL
                </label>
                <input
                  ref={supabaseUrlInputRef}
                  id="supabase-url-input"
                  type="url"
                  value={supabaseUrl}
                  onChange={(e) => {
                    setSupabaseUrl(e.target.value);
                    if (formError) setFormError(null);
                  }}
                  className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
                />
              </div>

              <div>
                <label htmlFor="supabase-key-input" className="mb-1 block text-xs font-semibold text-[var(--ink-muted)]">
                  Publishable / Anon Key
                </label>
                <input
                  id="supabase-key-input"
                  type="text"
                  value={supabaseKey}
                  onChange={(e) => setSupabaseKey(e.target.value)}
                  className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
                />
              </div>

              <div>
                <label htmlFor="carto-key-input" className="mb-1 block text-xs font-semibold text-[var(--ink-muted)]">
                  CARTO Basemap Key (optional)
                </label>
                <input
                  id="carto-key-input"
                  type="text"
                  value={cartoKey}
                  onChange={(e) => setCartoKey(e.target.value)}
                  placeholder="Leave blank to use watermark-free Esri tiles"
                  className="w-full rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-3 py-2 text-xs font-mono text-[var(--ink-primary)]"
                />
              </div>
            </div>
          </details>
        </div>

        <div className="sticky bottom-0 flex shrink-0 items-center justify-end gap-2 border-t border-[var(--border-subtle)] bg-[var(--bg-surface)] px-4 pb-[max(0.9rem,env(safe-area-inset-bottom,0px))] pt-3">
          <button
            type="button"
            onClick={closeModal}
            className="rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-4 py-2.5 text-sm font-semibold text-[var(--ink-primary)]"
          >
            Cancel
          </button>
          <button
            type="submit"
            className="rounded-xl bg-emerald-700 px-5 py-2.5 text-sm font-bold text-white"
          >
            Save
          </button>
        </div>
      </form>
    </dialog>
  );
}
