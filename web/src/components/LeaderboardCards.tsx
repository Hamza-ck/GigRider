import { motion } from 'framer-motion';
import { ArrowRight, Clock, Gauge, MapPin } from 'lucide-react';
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
        className={`flex w-full items-center gap-3 rounded-2xl border p-3.5 text-left shadow-sm transition-colors ${
          item.isSelf || selected
            ? 'border-emerald-600/50 bg-[var(--bg-surface)]'
            : 'border-[var(--border-subtle)] bg-[var(--bg-surface)]'
        }`}
      >
        <div
          className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-sm font-black ${
            isFirst
              ? 'bg-[#20C95A] text-[#091E12]'
              : 'bg-[var(--bg-elevated)] text-[var(--ink-primary)]'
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
              <span className="rounded-md bg-[#1C1D21] px-1.5 py-0.5 text-xs font-bold text-white dark:bg-white dark:text-[#111827]">
                YOU
              </span>
            )}
            {isFirst && (
              <span className="inline-flex items-center gap-1 rounded-md bg-[#20C95A]/20 px-1.5 py-0.5 text-xs font-bold text-[#15803d] dark:text-[#34d399]">
                <span className="h-1.5 w-1.5 rounded-full bg-[#16a34a]" aria-hidden="true" />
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

        <div className="flex shrink-0 items-center gap-2.5">
          <div className="text-right">
            <div className="inline-flex items-center gap-1 text-sm font-bold text-[var(--ink-primary)]">
              <Clock className="h-3.5 w-3.5 text-[#15803d] dark:text-[#34d399]" aria-hidden="true" />
              {item.waitFormatted}
            </div>
            <div className="text-xs font-medium text-[var(--ink-muted)]">waiting</div>
          </div>
          <span
            aria-hidden="true"
            className="flex h-7 w-7 items-center justify-center rounded-full bg-[#1C1D21] text-white dark:bg-white dark:text-[#111827]"
          >
            <ArrowRight className="h-3.5 w-3.5" />
          </span>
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
  const pct = Math.max(8, Math.min(100, Math.round(item.progressToStore * 100)));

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
        className={`w-full overflow-hidden rounded-2xl border text-left shadow-sm transition-colors ${
          item.isSelf || selected
            ? 'border-emerald-600/60'
            : 'border-[var(--border-subtle)]'
        } bg-[var(--bg-surface)]`}
      >
        <div className="flex items-center justify-between gap-3 bg-[#1C1D21] px-4 py-3 text-white">
          <div className="min-w-0 flex-1 space-y-1">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="truncate text-sm font-bold text-white">
                {item.riderName}
              </span>
              {item.isSelf && (
                <span className="rounded-md bg-white px-1.5 py-0.5 text-xs font-bold text-[#111827]">
                  YOU
                </span>
              )}
              {item.bikeTag && (
                <span className="text-xs font-medium text-slate-300">· {item.bikeTag}</span>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-1.5 text-xs font-medium text-slate-300">
              <span className="inline-flex items-center gap-1">
                <Gauge className="h-3 w-3 text-slate-300" aria-hidden="true" />
                {item.speedFormatted}
              </span>
              <span aria-hidden="true">•</span>
              <span className="inline-flex items-center gap-1">
                <span
                  className={`h-2 w-2 rounded-full ${item.isStale ? 'bg-red-400' : 'bg-[#20C95A]'}`}
                  aria-hidden="true"
                />
                <span className={item.isStale ? 'text-red-300' : 'text-[#4ade80]'}>
                  {item.isStale ? 'Stale' : 'Live'}
                </span>
              </span>
              <span>· {item.freshnessLabel}</span>
            </div>
          </div>

          <div className="shrink-0 text-right">
            <div className="text-base font-black leading-tight text-white">
              {item.etaFormatted}
            </div>
            <div className="text-xs font-medium text-slate-300">
              {item.distanceFormatted}
            </div>
          </div>
        </div>

        <div className="space-y-3 bg-[var(--bg-surface)] px-4 py-3">
          <div className="flex items-center justify-between gap-2 rounded-xl bg-[var(--bg-elevated)] px-3 py-2 text-xs font-semibold text-[var(--ink-primary)]">
            <span>Est #{item.projectedOverallPosition}</span>
            <span className="text-[var(--ink-muted)]">{item.gapFormatted}</span>
            <span>Return #{item.returningRank}</span>
          </div>

          <div className="flex items-center gap-3">
            <div className="h-1.5 flex-1 overflow-hidden rounded-full bg-[var(--bg-elevated)]">
              <motion.div
                className="h-full rounded-full bg-[#1C1D21] dark:bg-[#20C95A]"
                initial={false}
                animate={{ width: `${pct}%` }}
                transition={{ type: 'spring', stiffness: 180, damping: 24 }}
              />
            </div>
            <span
              aria-hidden="true"
              className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-[#1C1D21] text-white dark:bg-white dark:text-[#111827]"
            >
              <ArrowRight className="h-3.5 w-3.5" />
            </span>
          </div>
        </div>
      </button>
    </motion.li>
  );
}
