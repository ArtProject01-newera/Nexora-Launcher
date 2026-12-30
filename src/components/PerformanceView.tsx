import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Activity,
  Clock,
  Cpu,
  Download,
  FileText,
  Gauge,
  MemoryStick,
  Play,
  Search,
  Trash2,
  Upload,
} from 'lucide-react';
import type { ActivityEvent, LaunchConfigModel, SavedVersionProfile } from '../types';
import { downloadJsonFile, formatBytes } from '../utils/storage';

interface PerformanceMemoryApi {
  usedJSHeapSize: number;
  totalJSHeapSize: number;
  jsHeapSizeLimit: number;
}

interface PerformanceWithMemory extends Performance {
  memory?: PerformanceMemoryApi;
}

interface BenchmarkResult {
  cpuElapsedMs: number;
  canvasElapsedMs: number;
  primesFound: number;
  canvasOps: number;
  totalMs: number;
  ranAt: string;
}

interface ImportedLog {
  name: string;
  sizeBytes: number;
  lines: string[];
}

interface PerformanceViewProps {
  config: LaunchConfigModel;
  savedProfiles: SavedVersionProfile[];
  activity: ActivityEvent[];
  onClearActivity: () => void;
}

export function PerformanceView({
  config,
  savedProfiles,
  activity,
  onClearActivity,
}: PerformanceViewProps) {
  const [fpsHistory, setFpsHistory] = useState<number[]>([]);
  const [currentFps, setCurrentFps] = useState<number>(0);
  const [avgFrameMs, setAvgFrameMs] = useState<number>(0);
  const [memInfo, setMemInfo] = useState<PerformanceMemoryApi | null>(null);
  const [benchmarking, setBenchmarking] = useState(false);
  const [benchmarkResult, setBenchmarkResult] = useState<BenchmarkResult | null>(null);
  const [logSearch, setLogSearch] = useState('');
  const [importedLog, setImportedLog] = useState<ImportedLog | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  // Real requestAnimationFrame FPS monitor
  useEffect(() => {
    let rafId = 0;
    let frames = 0;
    let lastStamp = performance.now();
    let windowStart = lastStamp;
    let sumDelta = 0;

    const tick = (now: number) => {
      const delta = now - lastStamp;
      lastStamp = now;
      if (delta > 0 && delta < 1000) {
        frames += 1;
        sumDelta += delta;
      }
      const elapsed = now - windowStart;
      if (elapsed >= 500) {
        const fps = Math.round((frames * 1000) / elapsed);
        const avgMs = frames > 0 ? sumDelta / frames : 0;
        setCurrentFps(fps);
        setAvgFrameMs(Number(avgMs.toFixed(1)));
        setFpsHistory((prev) => [...prev.slice(-39), fps]);
        frames = 0;
        sumDelta = 0;
        windowStart = now;

        const perfMem = (performance as PerformanceWithMemory).memory;
        setMemInfo(perfMem ? { ...perfMem } : null);
      }
      rafId = requestAnimationFrame(tick);
    };

    rafId = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(rafId);
  }, []);

  const totalPlaytimeMinutes = useMemo(
    () => savedProfiles.reduce((acc, p) => acc + (p.playtimeMinutes ?? 0), 0),
    [savedProfiles]
  );

  const minFps = useMemo(
    () => (fpsHistory.length ? Math.min(...fpsHistory) : 0),
    [fpsHistory]
  );

  const avgFps = useMemo(
    () =>
      fpsHistory.length
        ? Math.round(fpsHistory.reduce((a, b) => a + b, 0) / fpsHistory.length)
        : 0,
    [fpsHistory]
  );

  const runBenchmark = () => {
    setBenchmarking(true);
    setTimeout(() => {
      // Real CPU prime sieve benchmark
      const cpuStart = performance.now();
      let primes = 0;
      const limit = 160000;
      for (let n = 2; n <= limit; n++) {
        if (n === 2) {
          primes += 1;
          continue;
        }
        if (n % 2 === 0) continue;
        let isPrime = true;
        const root = Math.floor(Math.sqrt(n));
        for (let i = 3; i <= root; i += 2) {
          if (n % i === 0) {
            isPrime = false;
            break;
          }
        }
        if (isPrime) primes += 1;
      }
      const cpuElapsed = performance.now() - cpuStart;

      // Real 2D Canvas draw throughput benchmark
      const canvasOps = 4000;
      const canvasStart = performance.now();
      const canvas = canvasRef.current;
      if (canvas) {
        const ctx = canvas.getContext('2d');
        if (ctx) {
          ctx.clearRect(0, 0, canvas.width, canvas.height);
          for (let i = 0; i < canvasOps; i++) {
            const x = (i * 17) % canvas.width;
            const y = (i * 29) % canvas.height;
            ctx.fillStyle = i % 2 === 0 ? 'rgba(139, 53, 255, 0.35)' : 'rgba(182, 107, 255, 0.25)';
            ctx.fillRect(x, y, 8, 8);
          }
        }
      }
      const canvasElapsed = performance.now() - canvasStart;

      setBenchmarkResult({
        cpuElapsedMs: Number(cpuElapsed.toFixed(1)),
        canvasElapsedMs: Number(canvasElapsed.toFixed(1)),
        primesFound: primes,
        canvasOps,
        totalMs: Number((cpuElapsed + canvasElapsed).toFixed(1)),
        ranAt: new Date().toLocaleTimeString(),
      });
      setBenchmarking(false);
    }, 30);
  };

  const handleImportLog = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      setImportedLog({
        name: file.name,
        sizeBytes: file.size,
        lines: text.split(/\r?\n/).slice(-500),
      });
    } finally {
      e.target.value = '';
    }
  };

  const filteredLogLines = useMemo(() => {
    const q = logSearch.trim().toLowerCase();
    if (importedLog) {
      return q
        ? importedLog.lines.filter((line) => line.toLowerCase().includes(q))
        : importedLog.lines;
    }
    return activity
      .map((ev) => `[${ev.timestamp}] [${ev.tone.toUpperCase()}] [${ev.kind}] ${ev.title} — ${ev.detail}`)
      .filter((line) => (q ? line.toLowerCase().includes(q) : true));
  }, [importedLog, activity, logSearch]);

  const exportDiagnosticBundle = () => {
    downloadJsonFile(`nexora-diagnostics-${new Date().toISOString().slice(0, 10)}.json`, {
      exportedAt: new Date().toISOString(),
      configuredRamMb: config.allocatedRamMb,
      configuredRenderer: config.renderer,
      configuredJavaMajor: config.javaMajor,
      browserFpsSnapshot: { currentFps, minFps, avgFps, avgFrameMs },
      browserHeapMemory: memInfo,
      lastBenchmark: benchmarkResult,
      instanceCount: savedProfiles.length,
      totalPlaytimeMinutes,
      recentEvents: activity.slice(0, 100),
    });
  };

  const sparkPath = useMemo(() => {
    if (fpsHistory.length < 2) return '';
    const max = Math.max(60, ...fpsHistory);
    return fpsHistory
      .map((val, idx) => {
        const x = (idx / (fpsHistory.length - 1)) * 100;
        const y = 100 - Math.min(100, (val / max) * 100);
        return `${idx === 0 ? 'M' : 'L'} ${x.toFixed(1)} ${y.toFixed(1)}`;
      })
      .join(' ');
  }, [fpsHistory]);

  return (
    <div className="nx-fade-in space-y-4">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
            Performance <span className="text-[var(--nx-accent-bright)]">&amp; Diagnostics</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Live frame rate, browser heap memory, instance playtime, timed CPU/canvas benchmark, and crash/log viewer.
          </p>
        </div>

        <button
          type="button"
          onClick={exportDiagnosticBundle}
          className="nx-panel inline-flex min-h-[38px] items-center gap-2 self-start whitespace-nowrap rounded-xl px-4 py-2 text-xs font-semibold text-purple-200 hover:border-purple-400/60"
        >
          <Download className="h-3.5 w-3.5" />
          Export Diagnostics JSON
        </button>
      </div>

      {/* Live Metrics Strip */}
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <div className="nx-panel rounded-2xl p-4">
          <div className="flex items-center justify-between text-xs text-slate-400">
            <span>Live UI FPS</span>
            <Activity className="h-4 w-4 text-purple-400" />
          </div>
          <p className="mt-2 font-mono text-2xl font-bold nx-tabular text-white">
            {currentFps} <span className="text-xs font-normal text-slate-400">fps</span>
          </p>
          <p className="mt-1 font-mono text-[11px] nx-tabular text-slate-400">
            avg {avgFps} · min {minFps} · {avgFrameMs} ms/frame
          </p>
        </div>

        <div className="nx-panel rounded-2xl p-4">
          <div className="flex items-center justify-between text-xs text-slate-400">
            <span>Heap Memory</span>
            <MemoryStick className="h-4 w-4 text-sky-400" />
          </div>
          {memInfo ? (
            <>
              <p className="mt-2 font-mono text-2xl font-bold nx-tabular text-white">
                {formatBytes(memInfo.usedJSHeapSize)}
              </p>
              <p className="mt-1 font-mono text-[11px] nx-tabular text-slate-400">
                limit {formatBytes(memInfo.jsHeapSizeLimit)} · target JVM {config.allocatedRamMb} MB
              </p>
            </>
          ) : (
            <>
              <p className="mt-2 font-mono text-lg font-bold text-slate-200">
                {config.allocatedRamMb} MB JVM
              </p>
              <p className="mt-1 text-[11px] text-slate-500">
                Browser heap API unavailable (non-Chromium)
              </p>
            </>
          )}
        </div>

        <div className="nx-panel rounded-2xl p-4">
          <div className="flex items-center justify-between text-xs text-slate-400">
            <span>Tracked Playtime</span>
            <Clock className="h-4 w-4 text-emerald-400" />
          </div>
          <p className="mt-2 font-mono text-2xl font-bold nx-tabular text-white">
            {(totalPlaytimeMinutes / 60).toFixed(1)} <span className="text-xs font-normal text-slate-400">hrs</span>
          </p>
          <p className="mt-1 font-mono text-[11px] nx-tabular text-slate-400">
            {totalPlaytimeMinutes} min across {savedProfiles.length} instance(s)
          </p>
        </div>

        <div className="nx-panel rounded-2xl p-4">
          <div className="flex items-center justify-between text-xs text-slate-400">
            <span>Active Renderer</span>
            <Gauge className="h-4 w-4 text-amber-300" />
          </div>
          <p className="mt-2 font-mono text-2xl font-bold text-purple-200">{config.renderer}</p>
          <p className="mt-1 font-mono text-[11px] text-slate-400">
            Java {config.javaMajor} · Limit {config.fpsLimit} fps
          </p>
        </div>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* FPS Sparkline */}
        <section className="nx-panel rounded-2xl p-5 lg:col-span-7">
          <div className="mb-3 flex items-center justify-between">
            <h2 className="font-display text-sm font-bold text-white">Frame Rate Timeline</h2>
            <span className="font-mono text-[11px] text-slate-400">
              {fpsHistory.length} real samples (500ms window)
            </span>
          </div>
          <div className="h-40 w-full overflow-hidden rounded-xl border border-white/[0.08] bg-[#090c1a] p-3">
            {sparkPath ? (
              <svg viewBox="0 0 100 100" preserveAspectRatio="none" className="h-full w-full">
                <defs>
                  <linearGradient id="nxFpsGrad" x1="0" y1="0" x2="1" y2="0">
                    <stop offset="0%" stopColor="#8B35FF" />
                    <stop offset="100%" stopColor="#B66BFF" />
                  </linearGradient>
                </defs>
                <path
                  d={sparkPath}
                  fill="none"
                  stroke="url(#nxFpsGrad)"
                  strokeWidth="2.2"
                  vectorEffect="non-scaling-stroke"
                />
              </svg>
            ) : (
              <div className="flex h-full items-center justify-center text-xs text-slate-500">
                Collecting live requestAnimationFrame samples...
              </div>
            )}
          </div>
          <p className="mt-2 text-[11px] text-slate-500">
            Reflects the live browser/WebView UI loop. On Android, Minecraft Java FPS and system RAM snapshots are captured natively via PerformanceMonitor.kt and ActivityManager.
          </p>
        </section>

        {/* Timed Benchmark */}
        <section className="nx-panel flex flex-col justify-between rounded-2xl p-5 lg:col-span-5">
          <div>
            <div className="flex items-center justify-between gap-2">
              <h2 className="inline-flex items-center gap-2 font-display text-sm font-bold text-white">
                <Cpu className="h-4 w-4 text-purple-400" />
                Timed CPU &amp; Canvas Benchmark
              </h2>
              <button
                type="button"
                onClick={runBenchmark}
                disabled={benchmarking}
                className="nx-play-btn inline-flex min-h-[34px] items-center gap-1.5 whitespace-nowrap rounded-xl px-3.5 py-1.5 text-xs font-bold text-white disabled:opacity-50"
              >
                <Play className="h-3.5 w-3.5 fill-current" />
                {benchmarking ? 'Running...' : 'Run Benchmark'}
              </button>
            </div>
            <p className="mt-1.5 text-xs text-slate-400">
              Executes a real 160,000-number prime sieve plus 4,000 2D canvas draw operations. Lower time is faster.
            </p>

            <canvas
              ref={canvasRef}
              width={320}
              height={64}
              className="mt-3 h-16 w-full rounded-xl border border-white/[0.08] bg-[#090c1a]"
            />
          </div>

          {benchmarkResult ? (
            <dl className="mt-3 grid grid-cols-3 gap-2">
              <div className="rounded-xl bg-[#0b0e1e] p-2.5">
                <dt className="text-[10px] text-slate-400">CPU Sieve</dt>
                <dd className="mt-0.5 font-mono text-sm font-bold nx-tabular text-purple-200">
                  {benchmarkResult.cpuElapsedMs} ms
                </dd>
              </div>
              <div className="rounded-xl bg-[#0b0e1e] p-2.5">
                <dt className="text-[10px] text-slate-400">2D Canvas</dt>
                <dd className="mt-0.5 font-mono text-sm font-bold nx-tabular text-sky-300">
                  {benchmarkResult.canvasElapsedMs} ms
                </dd>
              </div>
              <div className="rounded-xl bg-[#0b0e1e] p-2.5">
                <dt className="text-[10px] text-slate-400">Total</dt>
                <dd className="mt-0.5 font-mono text-sm font-bold nx-tabular text-emerald-300">
                  {benchmarkResult.totalMs} ms
                </dd>
              </div>
            </dl>
          ) : (
            <p className="mt-3 text-[11px] text-slate-500">
              No benchmark executed in this session yet.
            </p>
          )}
        </section>
      </div>

      {/* Playtime Per Instance */}
      {savedProfiles.length > 0 && (
        <section className="nx-panel rounded-2xl p-5">
          <h2 className="mb-3 font-display text-sm font-bold text-white">Playtime by Instance</h2>
          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
            {savedProfiles.map((prof) => {
              const mins = prof.playtimeMinutes ?? 0;
              return (
                <div
                  key={prof.id}
                  className="rounded-xl border border-white/[0.08] bg-[#0b0e1e] p-3"
                >
                  <p className="truncate font-display text-xs font-bold text-white">{prof.name}</p>
                  <p className="mt-0.5 truncate font-mono text-[11px] text-slate-400">
                    {prof.loader} · {prof.renderer ?? config.renderer} · {prof.ramMb ?? config.allocatedRamMb} MB
                  </p>
                  <p className="mt-1.5 font-mono text-xs font-semibold nx-tabular text-purple-300">
                    {mins} min tracked
                  </p>
                </div>
              );
            })}
          </div>
        </section>
      )}

      {/* Crash Report & Log Viewer */}
      <section className="nx-panel overflow-hidden rounded-2xl">
        <div className="flex flex-col justify-between gap-3 border-b border-white/[0.08] p-4 sm:flex-row sm:items-center">
          <div>
            <h2 className="inline-flex items-center gap-2 font-display text-sm font-bold text-white">
              <FileText className="h-4 w-4 text-purple-400" />
              {importedLog ? `Log File: ${importedLog.name}` : 'Launcher Event & Crash Log Viewer'}
            </h2>
            <p className="mt-0.5 text-[11px] text-slate-400">
              {importedLog
                ? `${importedLog.lines.length} lines · ${formatBytes(importedLog.sizeBytes)}`
                : `${activity.length} recorded launcher event(s)`}
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <div className="relative">
              <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500" />
              <input
                type="text"
                value={logSearch}
                onChange={(e) => setLogSearch(e.target.value)}
                placeholder="Filter logs..."
                className="nx-input w-44 rounded-lg py-1.5 pl-8 pr-2.5 text-xs"
              />
            </div>
            <input
              ref={fileInputRef}
              type="file"
              accept=".log,.txt"
              onChange={handleImportLog}
              className="hidden"
            />
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              className="inline-flex min-h-[32px] items-center gap-1.5 rounded-lg border border-purple-500/40 bg-purple-500/15 px-3 py-1 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
            >
              <Upload className="h-3.5 w-3.5" />
              Open .log/.txt
            </button>
            {importedLog ? (
              <button
                type="button"
                onClick={() => setImportedLog(null)}
                className="inline-flex min-h-[32px] items-center gap-1.5 rounded-lg border border-white/15 px-3 py-1 text-xs font-medium text-slate-200 hover:border-purple-400/50"
              >
                Show Activity
              </button>
            ) : (
              <button
                type="button"
                onClick={onClearActivity}
                className="inline-flex min-h-[32px] items-center gap-1.5 rounded-lg border border-white/15 px-3 py-1 text-xs font-medium text-slate-300 hover:border-rose-400/50 hover:text-rose-200"
              >
                <Trash2 className="h-3.5 w-3.5" />
                Clear
              </button>
            )}
          </div>
        </div>

        <div className="max-h-72 overflow-y-auto bg-[#070914] p-4 font-mono text-[11px] leading-relaxed text-slate-300">
          {filteredLogLines.length === 0 ? (
            <p className="text-slate-500">No log lines match the current filter.</p>
          ) : (
            filteredLogLines.map((line, i) => (
              <div
                key={i}
                className={`whitespace-pre-wrap break-words ${
                  /error|exception|fatal|crash|warning/i.test(line)
                    ? 'text-rose-300'
                    : /success|ready|saved/i.test(line)
                      ? 'text-emerald-300'
                      : 'text-slate-300'
                }`}
              >
                {line}
              </div>
            ))
          )}
        </div>
      </section>
    </div>
  );
}
