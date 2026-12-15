import type { RiderAppState } from './types';

interface NativeAndroidBridge {
  getStateJson(): string;
  startGps(): void;
  stopGps(): void;
  checkInAtStore(): void;
  markHeadingBack(): void;
  markOutOnDelivery(): void;
  leaveQueue(): void;
  refreshNow(): void;
  dismissBanner(): void;
  requestOverlayPermission(): void;
  setSystemBarDark(isDark: boolean): void;
  saveSettings(rawJson: string): void;
}

declare global {
  interface Window {
    AndroidBridge?: NativeAndroidBridge;
    __onRiderState?: (json: string) => void;
  }
}

const FALLBACK_STATE: RiderAppState = {
  connectionState: 'CONNECTING',
  isTrackingServiceRunning: false,
  isSyncing: false,
  syncError: null,
  statusBanner: null,
  permissions: {
    hasLocationPermission: false,
    hasOverlayPermission: false,
  },
  settings: {
    riderId: 'browser-preview',
    riderName: 'Rider Preview',
    bikeTag: '',
    supabaseUrl: 'https://ladjtpgqjvqoxhwwushx.supabase.co',
    supabaseAnonKey: '',
    cartoApiKey: '',
    floatingOverlayEnabled: false,
    hasSupabaseConfig: true,
    store: {
      storeId: 'blinkit-store-1',
      storeName: 'Blinkit Dark Store',
      lat: 22.539589297032663,
      lng: 88.26112616209282,
      enterRadiusMeters: 200,
      exitRadiusMeters: 280,
    },
  },
  localState: {
    status: 'OFFLINE',
    smoothSpeedMs: 3.0,
    speedFormatted: '11 km/h',
    lastLat: 22.539589297032663,
    lastLng: 88.26112616209282,
    lastDistanceMeters: 0,
    distanceFormatted: '0 m',
    lastEtaSeconds: 0,
    etaFormatted: 'At store',
    lastUpdatedAtMs: 0,
  },
  leaderboard: {
    generatedAtMs: Date.now(),
    onDeliveryCount: 0,
    selfPosition: {
      status: 'OFFLINE',
      waitingRank: null,
      returningRank: null,
      projectedOverallPosition: null,
      headline: 'GPS Auto-Queue Paused',
      subline: 'Enable GPS — riders within 200m of store join automatically',
    },
    waiting: [],
    returning: [],
  },
};

export function readInitialState(): RiderAppState {
  try {
    const raw = window.AndroidBridge?.getStateJson();
    if (raw) return JSON.parse(raw) as RiderAppState;
  } catch {
    // Fallback below
  }
  return FALLBACK_STATE;
}

export function subscribeToNativeState(onState: (state: RiderAppState) => void): () => void {
  window.__onRiderState = (rawJson: string) => {
    try {
      const parsed = JSON.parse(rawJson) as RiderAppState;
      onState(parsed);
    } catch {
      // Ignore malformed bridge frames
    }
  };
  return () => {
    delete window.__onRiderState;
  };
}

export const bridge = {
  isAndroid: () => Boolean(window.AndroidBridge),
  startGps: () => window.AndroidBridge?.startGps(),
  stopGps: () => window.AndroidBridge?.stopGps(),
  checkInAtStore: () => window.AndroidBridge?.checkInAtStore(),
  markHeadingBack: () => window.AndroidBridge?.markHeadingBack(),
  markOutOnDelivery: () => window.AndroidBridge?.markOutOnDelivery(),
  leaveQueue: () => window.AndroidBridge?.leaveQueue(),
  refreshNow: () => window.AndroidBridge?.refreshNow(),
  dismissBanner: () => window.AndroidBridge?.dismissBanner(),
  requestOverlayPermission: () => window.AndroidBridge?.requestOverlayPermission(),
  setSystemBarDark: (isDark: boolean) => window.AndroidBridge?.setSystemBarDark(isDark),
  saveSettings: (payload: {
    riderName: string;
    bikeTag: string;
    supabaseUrl: string;
    supabaseAnonKey: string;
    cartoApiKey: string;
    floatingOverlayEnabled: boolean;
    store: {
      storeId: string;
      storeName: string;
      lat: number;
      lng: number;
    };
  }) => window.AndroidBridge?.saveSettings(JSON.stringify(payload)),
};
