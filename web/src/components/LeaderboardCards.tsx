import { motion } from 'framer-motion';
import { Clock, Gauge, MapPin } from 'lucide-react';
import type { ReturningRiderItem, WaitingRiderItem } from '../types';

interface WaitingCardProps {
  item: WaitingRiderItem;
  selected: boolean;
  onSelect: () => void;
}

export function WaitingRiderCard({ item, selected, onSelect }: WaitingCardProps) {
  const isFirst = item.waitPosition === 1;

  return (
    <motion.li
      layout
      initial={{ opacity: 0, y: 12, scale: 0.98 }}
      animate={{ opacity: 1, y: 0, scale: 1 }}
      exit={{ opacity: 0, scale: 0.96 }}
      transition={{ type: 'spring', stiffness: 360, damping: 28 }}
    >
      <button
        type="button"
        onClick={onSelect}
        className={`flex w-full items-center gap-3 rounded-2xl border p-3.5 text-left transition-colors ${
          item.isSelf
            ? 'border-yellow-400 bg-[var(--bg-surface)] ring-2 ring-yellow-400/35'
            : selected
              ? 'border-emerald-500 bg-[var(--bg-surface)]'
              : 'border-[var(--border-subtle)] bg-[var(--bg-surface)]'
        }`}
      >
        <div
          className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-sm font-black ${
            isFirst
              ? 'bg-emerald-600 text-white shadow-sm shadow-emerald-600/30'
              : 'bg-emerald-500/15 text-emerald-600 dark:text-emerald-400'
          }`}
        >
          #{item.waitPosition}
        </div>

        <div className="min-w-0 flex-1 space-y-1">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="truncate text-sm font-extrabold text-[var(--ink-primary)]">
              {item.riderName}
            </span>
            {item.isSelf && (
              <span className="rounded-md bg-yellow-400 px-1.5 py-0.5 text-[10px] font-black text-slate-950">
                YOU
              </span>
            )}
            {isFirst && (
              <span className="rounded-md bg-emerald-600 px-1.5 py-0.5 text-[10px] font-black text-white">
                NEXT UP
              </span>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-1.5 text-[11px] font-medium text-[var(--ink-muted)]">
            {item.bikeTag && <span>{item.bikeTag} ·</span>}
            <span className="rounded bg-[var(--bg-elevated)] px-1.5 py-0.5 text-[10px] font-bold">
              {item.checkInSource}
            </span>
            <span className="inline-flex items-center gap-0.5">
              <MapPin className="h-3 w-3" aria-hidden="true" />
              {item.distanceFormatted}
            </span>
            <span className={item.isStale ? 'font-bold text-red-500' : ''}>
              · {item.freshnessLabel}
            </span>
          </div>
        </div>

        <div className="shrink-0 text-right">
          <div className="inline-flex items-center gap-1 text-sm font-black text-[var(--ink-primary)]">
            <Clock className="h-3.5 w-3.5 text-emerald-500" aria-hidden="true" />
            {item.waitFormatted}
          </div>
          <div className="text-[11px] font-medium text-[var(--ink-muted)]">waiting</div>
        </div>
      </button>
    </motion.li>
  );
}

interface ReturningCardProps {
  item: ReturningRiderItem;
  selected: boolean;
  onSelect: () => void;
}

export function ReturningRiderCard({ item, selected, onSelect }: ReturningCardProps) {
  const pct = Math.max(6, Math.min(100, Math.round(item.progressToStore * 100)));

  return (
    <motion.li
      layout
      initial={{ opacity: 0, y: 12, scale: 0.98 }}
      animate={{ opacity: 1, y: 0, scale: 1 }}
      exit={{ opacity: 0, scale: 0.96 }}
      transition={{ type: 'spring', stiffness: 340, damping: 28 }}
    >
      <button
        type="button"
        onClick={onSelect}
        className={`flex w-full flex-col gap-2.5 rounded-2xl border p-3.5 text-left transition-colors ${
          item.isSelf
            ? 'border-yellow-400 bg-[var(--bg-surface)] ring-2 ring-yellow-400/35'
            : selected
              ? 'border-amber-500 bg-[var(--bg-surface)]'
              : 'border-[var(--border-subtle)] bg-[var(--bg-surface)]'
        }`}
      >
        <div className="flex w-full items-center gap-3">
          <div className="flex shrink-0 flex-col items-center">
            <div className="flex h-11 w-11 items-center justify-center rounded-full bg-amber-500/15 text-sm font-black text-amber-600 dark:text-amber-400">
              #{item.projectedOverallPosition}
            </div>
            <span className="mt-0.5 text-[10px] font-semibold text-[var(--ink-muted)]">Est</span>
          </div>

          <div className="min-w-0 flex-1 space-y-1">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="truncate text-sm font-extrabold text-[var(--ink-primary)]">
                {item.riderName}
              </span>
              {item.isSelf && (
                <span className="rounded-md bg-yellow-400 px-1.5 py-0.5 text-[10px] font-black text-slate-950">
                  YOU
                </span>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-1.5 text-[11px] font-medium text-[var(--ink-muted)]">
              {item.bikeTag && <span>{item.bikeTag} ·</span>}
              <span className="inline-flex items-center gap-0.5 font-semibold text-[var(--ink-primary)]">
                <Gauge className="h-3 w-3 text-amber-500" aria-hidden="true" />
                {item.speedFormatted}
              </span>
              <span className={item.isStale ? 'font-bold text-red-500' : ''}>
                · {item.freshnessLabel}
              </span>
            </div>
          </div>

          <div className="shrink-0 text-right">
            <div className="text-base font-black text-amber-500">{item.etaFormatted}</div>
            <div className="text-xs font-bold text-[var(--ink-primary)]">{item.distanceFormatted}</div>
          </div>
        </div>

        {/* Dynamic arrival progress bar */}
        <div className="h-2 w-full overflow-hidden rounded-full bg-[var(--bg-elevated)]">
          <motion.div
            className={`h-full rounded-full ${item.isSelf ? 'bg-yellow-400' : 'bg-amber-500'}`}
            initial={false}
            animate={{ width: `${pct}%` }}
            transition={{ type: 'spring', stiffness: 180, damping: 24 }}
          />
        </div>

        <div className="flex items-center justify-between text-[11px] font-medium text-[var(--ink-muted)]">
          <span>{item.gapFormatted}</span>
          <span>Return #{item.returningRank}</span>
        </div>
      </button>
    </motion.li>
  );
}
