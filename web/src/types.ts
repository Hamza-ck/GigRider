export type RiderStatus = 'WAITING' | 'RETURNING' | 'ON_DELIVERY' | 'OFFLINE';
export type ConnectionState = 'UNCONFIGURED' | 'CONNECTING' | 'LIVE_REALTIME' | 'POLLING_FALLBACK';
export type ThemePreference = 'system' | 'light' | 'dark';

export interface StoreConfig {
  storeId: string;
  storeName: string;
  lat: number;
  lng: number;
  enterRadiusMeters: number;
  exitRadiusMeters: number;
}

export interface WaitingRiderItem {
  riderId: string;
  riderName: string;
  bikeTag: string;
  lat: number;
  lng: number;
  distanceMeters: number;
  distanceFormatted: string;
  speedMs: number;
  checkInSource: string;
  waitPosition: number;
  waitingDurationMs: number;
  waitFormatted: string;
  isSelf: boolean;
  isStale: boolean;
  updatedAtMs: number;
  freshnessLabel: string;
}

export interface ReturningRiderItem {
  riderId: string;
  riderName: string;
  bikeTag: string;
  lat: number;
  lng: number;
  distanceMeters: number;
  distanceFormatted: string;
  speedMs: number;
  speedFormatted: string;
  etaSeconds: number;
  etaFormatted: string;
  etaCompact: string;
  returningRank: number;
  projectedOverallPosition: number;
  etaGapFromAheadSec: number | null;
  gapFormatted: string;
  progressToStore: number;
  isSelf: boolean;
  isStale: boolean;
  updatedAtMs: number;
  freshnessLabel: string;
}

export interface SelfQueuePosition {
  status: RiderStatus;
  waitingRank: number | null;
  returningRank: number | null;
  projectedOverallPosition: number | null;
  headline: string;
  subline: string;
}

export interface RiderAppState {
  connectionState: ConnectionState;
  isTrackingServiceRunning: boolean;
  isSyncing: boolean;
  syncError: string | null;
  statusBanner: string | null;
  permissions: {
    hasLocationPermission: boolean;
    hasOverlayPermission: boolean;
  };
  settings: {
    riderId: string;
    riderName: string;
    bikeTag: string;
    supabaseUrl: string;
    supabaseAnonKey: string;
    cartoApiKey: string;
    floatingOverlayEnabled: boolean;
    hasSupabaseConfig: boolean;
    store: StoreConfig;
  };
  localState: {
    status: RiderStatus;
    smoothSpeedMs: number;
    speedFormatted: string;
    lastLat: number;
    lastLng: number;
    lastDistanceMeters: number;
    distanceFormatted: string;
    lastEtaSeconds: number;
    etaFormatted: string;
    lastUpdatedAtMs: number;
  };
  leaderboard: {
    generatedAtMs: number;
    onDeliveryCount: number;
    selfPosition: SelfQueuePosition;
    waiting: WaitingRiderItem[];
    returning: ReturningRiderItem[];
  };
}
