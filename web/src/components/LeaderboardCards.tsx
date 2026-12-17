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
        className={`flex w-full items-center gap-3 rounded-2xl border border-[var(--border-subtle)] p-3.5 text-left transition-colors ${
          item.isSelf || selected ? 'bg-emerald-500/[0.06]' : 'bg-[var(--bg-surface)]'
        }`}
      >
        <div
          className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-sm font-black ${
            isFirst
              ? 'bg-emerald-700 text-white'
              : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-400'
          }`}
        >
          #{item.waitPosition}
        </div>

        <div className="min-w-0 flex-1 space-y-1">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="truncate text-sm font-bold text-[var(--ink-primary)]">
              {item.riderName}
            </span>
            {item.isSelf && (
              <span className="rounded-md bg-[var(--ink-primary)] px-1.5 py-0.5 text-xs font-bold text-[var(--bg-surface)]">
                YOU
              </span>
            )}
            {isFirst && (
              <span className="rounded-md bg-emerald-700 px-1.5 py-0.5 text-xs font-bold text-white">
                NEXT
              </span>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-1.5 text-xs font-medium text-[var(--ink-muted)]">
            {item.bikeTag && <span>{item.bikeTag} ·</span>}
            <span>{item.checkInSource}</span>
            <span className="inline-flex items-center gap-0.5">
              · <MapPin className="h-3 w-3" aria-hidden="true" />
              {item.distanceFormatted}
            </span>
            <span className={item.isStale ? 'font-bold text-red-600 dark:text-red-400' : ''}>
              · {item.freshnessLabel}
            </span>
          </div>
        </div>

        <div className="shrink-0 text-right">
          <div className="inline-flex items-center gap-1 text-sm font-bold text-[var(--ink-primary)]">
            <Clock className="h-3.5 w-3.5 text-emerald-700 dark:text-emerald-400" aria-hidden="true" />
            {item.waitFormatted}
          </div>
          <div className="text-xs font-medium text-[var(--ink-muted)]">waiting</div>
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
        className={`flex w-full flex-col gap-2.5 rounded-2xl border border-[var(--border-subtle)] p-3.5 text-left transition-colors ${
          item.isSelf || selected ? 'bg-emerald-500/[0.06]' : 'bg-[var(--bg-surface)]'
        }`}
      >
        <div className="flex w-full items-center gap-3">
          <div className="flex shrink-0 flex-col items-center">
            <div className="flex h-11 w-11 items-center justify-center rounded-full bg-[var(--bg-elevated)] text-sm font-black text-[var(--ink-primary)]">
              #{item.projectedOverallPosition}
            </div>
            <span className="mt-0.5 text-xs font-medium text-[var(--ink-muted)]">Est</span>
          </div>

          <div className="min-w-0 flex-1 space-y-1">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="truncate text-sm font-bold text-[var(--ink-primary)]">
                {item.riderName}
              </span>
              {item.isSelf && (
                <span className="rounded-md bg-[var(--ink-primary)] px-1.5 py-0.5 text-xs font-bold text-[var(--bg-surface)]">
                  YOU
                </span>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-1.5 text-xs font-medium text-[var(--ink-muted)]">
              {item.bikeTag && <span>{item.bikeTag} ·</span>}
              <span className="inline-flex items-center gap-0.5 font-semibold text-[var(--ink-primary)]">
                <Gauge className="h-3 w-3 text-[var(--ink-muted)]" aria-hidden="true" />
                {item.speedFormatted}
              </span>
              <span className={item.isStale ? 'font-bold text-red-600 dark:text-red-400' : ''}>
                · {item.freshnessLabel}
              </span>
            </div>
          </div>

          <div className="shrink-0 text-right">
            <div className="text-sm font-black text-amber-700 dark:text-amber-400">
              {item.etaFormatted}
            </div>
            <div className="text-xs font-semibold text-[var(--ink-primary)]">
              {item.distanceFormatted}
            </div>
          </div>
        </div>

        <div className="h-1.5 w-full overflow-hidden rounded-full bg-[var(--bg-elevated)]">
          <motion.div
            className="h-full rounded-full bg-emerald-700 dark:bg-emerald-400"
            initial={false}
            animate={{ width: `${pct}%` }}
            transition={{ type: 'spring', stiffness: 180, damping: 24 }}
          />
        </div>

        <div className="flex items-center justify-between text-xs font-medium text-[var(--ink-muted)]">
          <span>{item.gapFormatted}</span>
          <span>Return #{item.returningRank}</span>
        </div>
      </button>
    </motion.li>
  );
}
