import { useEffect, useMemo, useRef } from 'react';
import L from 'leaflet';
import { LocateFixed, Maximize2, Minimize2, Navigation, Store } from 'lucide-react';
import type { ReturningRiderItem, StoreConfig, WaitingRiderItem } from '../types';

interface LiveQueueMapProps {
  store: StoreConfig;
  waiting: WaitingRiderItem[];
  returning: ReturningRiderItem[];
  selfLat: number;
  selfLng: number;
  hasGpsFix: boolean;
  isDark: boolean;
  cartoApiKey: string;
  expanded: boolean;
  focusTarget: { lat: number; lng: number; seq: number } | null;
  onToggleExpand: () => void;
  onSelectRider: (riderId: string) => void;
}

function escapeHtml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function LiveQueueMap({
  store,
  waiting,
  returning,
  selfLat,
  selfLng,
  hasGpsFix,
  isDark,
  cartoApiKey,
  expanded,
  focusTarget,
  onToggleExpand,
  onSelectRider,
}: LiveQueueMapProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const tileLayerRef = useRef<L.TileLayer | null>(null);
  const storeLayerRef = useRef<L.LayerGroup | null>(null);
  const ridersLayerRef = useRef<L.LayerGroup | null>(null);
  const hasAutoFittedRef = useRef(false);
  const lastMarkerSigRef = useRef('');

  const prefersReducedMotion = useMemo(() => {
    if (typeof window === 'undefined' || !window.matchMedia) return false;
    return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  }, []);

  // Initialize Leaflet map once
  useEffect(() => {
    if (!containerRef.current || mapRef.current) return;

    const map = L.map(containerRef.current, {
      center: [store.lat, store.lng],
      zoom: 15,
      zoomControl: false,
      attributionControl: true,
    });

    const storeLayer = L.layerGroup().addTo(map);
    const ridersLayer = L.layerGroup().addTo(map);

    mapRef.current = map;
    storeLayerRef.current = storeLayer;
    ridersLayerRef.current = ridersLayer;

    return () => {
      map.remove();
      mapRef.current = null;
      tileLayerRef.current = null;
      storeLayerRef.current = null;
      ridersLayerRef.current = null;
    };
  }, []);

  // Swap tile theme cleanly when light/dark or key changes
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;

    if (tileLayerRef.current) {
      map.removeLayer(tileLayerRef.current);
    }

    const trimmedKey = cartoApiKey.trim();
    let layer: L.TileLayer;
    if (trimmedKey) {
      const encodedKey = encodeURIComponent(trimmedKey);
      const tileUrl = isDark
        ? `https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png?key=${encodedKey}`
        : `https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png?key=${encodedKey}`;
      layer = L.tileLayer(tileUrl, {
        subdomains: 'abcd',
        maxZoom: 19,
        maxNativeZoom: 19,
        attribution: '&copy; OpenStreetMap &copy; CARTO',
      });
    } else {
      const tileUrl = isDark
        ? 'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}'
        : 'https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}';
      layer = L.tileLayer(tileUrl, {
        maxZoom: 19,
        maxNativeZoom: isDark ? 16 : 17,
        attribution: 'Tiles &copy; Esri &amp; OpenStreetMap',
      });
    }

    layer.addTo(map);
    tileLayerRef.current = layer;
  }, [isDark, cartoApiKey]);

  // Draw store geofence rings (200m auto-queue zone + 280m exit hysteresis)
  useEffect(() => {
    const layer = storeLayerRef.current;
    if (!layer) return;
    layer.clearLayers();

    // 280m exit hysteresis ring
    L.circle([store.lat, store.lng], {
      radius: store.exitRadiusMeters,
      color: '#64748b',
      weight: 1.5,
      dashArray: '4 6',
      fillOpacity: 0.02,
      interactive: false,
    }).addTo(layer);

    // 200m auto-queue geofence circle
    L.circle([store.lat, store.lng], {
      radius: store.enterRadiusMeters,
      color: '#16a34a',
      weight: 2,
      dashArray: '6 4',
      fillColor: '#22c55e',
      fillOpacity: 0.14,
      interactive: false,
    }).addTo(layer);

    const storeIcon = L.divIcon({
      className: '',
      html: `<div class="store-geofence-pulse" title="${escapeHtml(store.storeName)}">S</div>`,
      iconSize: [28, 28],
      iconAnchor: [14, 14],
    });

    L.marker([store.lat, store.lng], { icon: storeIcon, zIndexOffset: 500 })
      .bindTooltip(`${escapeHtml(store.storeName)} · 200m Auto-Queue`, {
        direction: 'top',
        offset: [0, -14],
      })
      .addTo(layer);
  }, [store.lat, store.lng, store.enterRadiusMeters, store.exitRadiusMeters, store.storeName]);

  // Build deterministic signature so map markers only re-create when coordinates/ranks change
  const markerSig = useMemo(() => {
    const w = waiting
      .map((x) => `${x.riderId}:${x.waitPosition}:${x.lat.toFixed(5)}:${x.lng.toFixed(5)}:${x.isSelf}`)
      .join('|');
    const r = returning
      .map(
        (x) =>
          `${x.riderId}:${x.projectedOverallPosition}:${x.etaCompact}:${x.lat.toFixed(5)}:${x.lng.toFixed(5)}:${x.isSelf}`
      )
      .join('|');
    return `${w}#${r}#${hasGpsFix ? `${selfLat.toFixed(5)},${selfLng.toFixed(5)}` : 'nogps'}`;
  }, [waiting, returning, hasGpsFix, selfLat, selfLng]);

  useEffect(() => {
    const map = mapRef.current;
    const layer = ridersLayerRef.current;
    if (!map || !layer) return;
    if (markerSig === lastMarkerSigRef.current) return;
    lastMarkerSigRef.current = markerSig;

    layer.clearLayers();
    const boundsPoints: L.LatLngExpression[] = [[store.lat, store.lng]];

    waiting.forEach((item) => {
      boundsPoints.push([item.lat, item.lng]);
      const safeName = escapeHtml(item.riderName.split(' ')[0]);
      const pillClass = `rider-map-pill rider-map-pill--waiting${item.isSelf ? ' rider-map-pill--self' : ''}`;
      const icon = L.divIcon({
        className: '',
        html: `<div class="${pillClass}">#${item.waitPosition} ${item.isSelf ? 'YOU' : safeName}</div>`,
        iconSize: [0, 0],
        iconAnchor: [24, 14],
      });
      const marker = L.marker([item.lat, item.lng], {
        icon,
        zIndexOffset: item.isSelf ? 900 : 350,
      }).addTo(layer);
      marker.on('click', () => onSelectRider(item.riderId));
    });

    returning.forEach((item) => {
      boundsPoints.push([item.lat, item.lng]);

      // Dynamic heading vector line from returning rider straight to store hub
      L.polyline(
        [
          [item.lat, item.lng],
          [store.lat, store.lng],
        ],
        {
          color: item.isSelf ? '#facc15' : '#f59e0b',
          weight: item.isSelf ? 3 : 2,
          opacity: item.isSelf ? 0.9 : 0.65,
          dashArray: '6 6',
          interactive: false,
        }
      ).addTo(layer);

      const safeName = escapeHtml(item.riderName.split(' ')[0]);
      const pillClass = `rider-map-pill rider-map-pill--returning${item.isSelf ? ' rider-map-pill--self' : ''}`;
      const icon = L.divIcon({
        className: '',
        html: `<div class="${pillClass}">#${item.projectedOverallPosition} · ${escapeHtml(item.etaCompact)} · ${item.isSelf ? 'YOU' : safeName}</div>`,
        iconSize: [0, 0],
        iconAnchor: [38, 14],
      });
      const marker = L.marker([item.lat, item.lng], {
        icon,
        zIndexOffset: item.isSelf ? 950 : 400,
      }).addTo(layer);
      marker.on('click', () => onSelectRider(item.riderId));
    });

    // Show self live GPS pin even when ON_DELIVERY or offline with a fix
    if (
      hasGpsFix &&
      !waiting.some((x) => x.isSelf) &&
      !returning.some((x) => x.isSelf)
    ) {
      boundsPoints.push([selfLat, selfLng]);
      const selfIcon = L.divIcon({
        className: '',
        html: `<div class="rider-map-pill rider-map-pill--self" style="background:#1e293b;color:#f8fafc;">YOU</div>`,
        iconSize: [0, 0],
        iconAnchor: [18, 14],
      });
      L.marker([selfLat, selfLng], { icon: selfIcon, zIndexOffset: 900 }).addTo(layer);
    }

    if (!hasAutoFittedRef.current) {
      hasAutoFittedRef.current = true;
      if (boundsPoints.length > 1) {
        map.fitBounds(L.latLngBounds(boundsPoints), { padding: [40, 40], maxZoom: 16 });
      } else {
        map.setView([store.lat, store.lng], 16);
      }
    }
  }, [markerSig, waiting, returning, hasGpsFix, selfLat, selfLng, store.lat, store.lng, onSelectRider]);

  // Resize Leaflet cleanly after Framer height transition
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;
    const timer = window.setTimeout(() => {
      map.invalidateSize({ animate: !prefersReducedMotion });
    }, 260);
    return () => window.clearTimeout(timer);
  }, [expanded, prefersReducedMotion]);

  // Smooth flyTo when tapping a rider card
  useEffect(() => {
    if (!focusTarget || !mapRef.current) return;
    if (prefersReducedMotion) {
      mapRef.current.setView([focusTarget.lat, focusTarget.lng], 16);
    } else {
      mapRef.current.flyTo([focusTarget.lat, focusTarget.lng], 16, { duration: 0.55 });
    }
  }, [focusTarget, prefersReducedMotion]);

  const handleFitAll = () => {
    const map = mapRef.current;
    if (!map) return;
    const pts: L.LatLngExpression[] = [[store.lat, store.lng]];
    waiting.forEach((w) => pts.push([w.lat, w.lng]));
    returning.forEach((r) => pts.push([r.lat, r.lng]));
    if (hasGpsFix) pts.push([selfLat, selfLng]);
    if (pts.length > 1) {
      map.fitBounds(L.latLngBounds(pts), {
        padding: [42, 42],
        maxZoom: 16,
        animate: !prefersReducedMotion,
      });
    } else {
      map.setView([store.lat, store.lng], 16);
    }
  };

  const handleCenterStore = () => {
    const map = mapRef.current;
    if (!map) return;
    if (prefersReducedMotion) map.setView([store.lat, store.lng], 16);
    else map.flyTo([store.lat, store.lng], 16, { duration: 0.45 });
  };

  const handleCenterSelf = () => {
    const map = mapRef.current;
    if (!map || !hasGpsFix) return;
    if (prefersReducedMotion) map.setView([selfLat, selfLng], 16);
    else map.flyTo([selfLat, selfLng], 16, { duration: 0.45 });
  };

  return (
    <section
      aria-label="Live store queue map"
      className="relative w-full overflow-hidden rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] shadow-sm transition-[height] duration-300"
      style={{ height: expanded ? 'min(60dvh, 460px)' : '250px' }}
    >
      <div
        ref={containerRef}
        className="h-full w-full"
        role="region"
        aria-label="Interactive live rider positions map"
        tabIndex={0}
      />

      {/* Top-left legend pill */}
      <div className="pointer-events-none absolute left-3 top-3 z-[450] flex flex-wrap items-center gap-1.5">
        <span className="inline-flex items-center gap-1.5 rounded-full bg-slate-950/85 px-2.5 py-1 text-[11px] font-bold text-white backdrop-blur">
          <span className="h-2 w-2 rounded-full bg-emerald-400" aria-hidden="true" />
          200m Auto-Queue
        </span>
        {returning.length > 0 && (
          <span className="inline-flex items-center gap-1.5 rounded-full bg-slate-950/85 px-2.5 py-1 text-[11px] font-bold text-amber-300 backdrop-blur">
            <span className="h-2 w-2 rounded-full bg-amber-400" aria-hidden="true" />
            {returning.length} En Route
          </span>
        )}
      </div>

      {/* Top-right floating map controls (>= 44px on touch) */}
      <div className="absolute right-2.5 top-2.5 z-[450] flex flex-col gap-1.5">
        <button
          type="button"
          onClick={onToggleExpand}
          aria-label={expanded ? 'Collapse map view' : 'Expand map view'}
          className="flex items-center justify-center rounded-xl border border-slate-700/60 bg-slate-950/85 p-2 text-white shadow-md backdrop-blur active:scale-95"
        >
          {expanded ? (
            <Minimize2 className="h-4 w-4" aria-hidden="true" />
          ) : (
            <Maximize2 className="h-4 w-4" aria-hidden="true" />
          )}
        </button>
        <button
          type="button"
          onClick={handleFitAll}
          aria-label="Fit store and all riders on map"
          className="flex items-center justify-center rounded-xl border border-slate-700/60 bg-slate-950/85 p-2 text-white shadow-md backdrop-blur active:scale-95"
        >
          <Navigation className="h-4 w-4" aria-hidden="true" />
        </button>
        <button
          type="button"
          onClick={handleCenterStore}
          aria-label="Center map on store geofence"
          className="flex items-center justify-center rounded-xl border border-slate-700/60 bg-slate-950/85 p-2 text-amber-300 shadow-md backdrop-blur active:scale-95"
        >
          <Store className="h-4 w-4" aria-hidden="true" />
        </button>
        {hasGpsFix && (
          <button
            type="button"
            onClick={handleCenterSelf}
            aria-label="Center map on my location"
            className="flex items-center justify-center rounded-xl border border-slate-700/60 bg-slate-950/85 p-2 text-emerald-400 shadow-md backdrop-blur active:scale-95"
          >
            <LocateFixed className="h-4 w-4" aria-hidden="true" />
          </button>
        )}
      </div>
    </section>
  );
}
