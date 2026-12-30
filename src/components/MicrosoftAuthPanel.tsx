import { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  Check,
  Copy,
  ExternalLink,
  KeyRound,
  Loader2,
  ShieldCheck,
  X,
} from 'lucide-react';
import type { MicrosoftAccountProfile, MicrosoftAuthStatusResponse } from '../types';

interface DeviceCodeState {
  userCode: string;
  deviceCode: string;
  verificationUri: string;
  expiresAtMs: number;
  intervalSec: number;
  message?: string;
}

interface MicrosoftAuthPanelProps {
  onAuthenticated: (profile: MicrosoftAccountProfile) => void;
  title?: string;
  compact?: boolean;
}

export function MicrosoftAuthPanel({
  onAuthenticated,
  title = 'Sign in with Microsoft Account',
  compact = false,
}: MicrosoftAuthPanelProps) {
  const [statusInfo, setStatusInfo] = useState<MicrosoftAuthStatusResponse | null>(null);
  const [statusLoading, setStatusLoading] = useState(true);
  const [starting, setStarting] = useState(false);
  const [device, setDevice] = useState<DeviceCodeState | null>(null);
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [pollingText, setPollingText] = useState<string>('Waiting for Microsoft verification...');
  const [secondsLeft, setSecondsLeft] = useState<number>(0);

  const pollTimerRef = useRef<number | null>(null);
  const cancelledRef = useRef(false);

  const stopPolling = useCallback(() => {
    cancelledRef.current = true;
    if (pollTimerRef.current !== null) {
      window.clearTimeout(pollTimerRef.current);
      pollTimerRef.current = null;
    }
  }, []);

  useEffect(() => {
    let active = true;
    setStatusLoading(true);
    fetch('/api/auth/microsoft/status')
      .then((res) => (res.ok ? res.json() : null))
      .then((data: MicrosoftAuthStatusResponse | null) => {
        if (active) setStatusInfo(data);
      })
      .catch(() => {
        if (active) setStatusInfo(null);
      })
      .finally(() => {
        if (active) setStatusLoading(false);
      });
    return () => {
      active = false;
      stopPolling();
    };
  }, [stopPolling]);

  useEffect(() => {
    if (!device) {
      setSecondsLeft(0);
      return;
    }
    const update = () => {
      setSecondsLeft(Math.max(0, Math.floor((device.expiresAtMs - Date.now()) / 1000)));
    };
    update();
    const timer = window.setInterval(update, 1000);
    return () => window.clearInterval(timer);
  }, [device]);

  const schedulePoll = useCallback(
    (dev: DeviceCodeState, delaySec: number) => {
      pollTimerRef.current = window.setTimeout(async () => {
        if (cancelledRef.current) return;
        if (Date.now() >= dev.expiresAtMs) {
          setDevice(null);
          setError('Device code expired before sign-in completed. Please try again.');
          return;
        }
        try {
          const res = await fetch('/api/auth/microsoft/poll', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ deviceCode: dev.deviceCode }),
          });
          const body = (await res.json().catch(() => ({}))) as {
            status?: string;
            error?: string;
            profile?: {
              sessionId: string;
              uuid: string;
              username: string;
              skinUrl?: string | null;
              ownsGame: boolean;
              expiresAt?: string;
            };
          };
          if (cancelledRef.current) return;

          if (res.ok && body.status === 'authenticated' && body.profile) {
            stopPolling();
            setDevice(null);
            setError(null);
            onAuthenticated({
              id: `ms_${body.profile.uuid}`,
              username: body.profile.username,
              uuid: body.profile.uuid,
              mode: 'microsoft',
              skinUrl: body.profile.skinUrl ?? null,
              ownsGame: Boolean(body.profile.ownsGame),
              expiresAt: body.profile.expiresAt,
              authState: 'authenticated',
              createdAt: new Date().toISOString(),
              sessionId: body.profile.sessionId,
            });
            return;
          }

          if (body.status === 'pending') {
            setPollingText('Waiting for browser approval...');
            schedulePoll(dev, dev.intervalSec);
            return;
          }

          if (body.status === 'slow_down') {
            const nextInterval = dev.intervalSec + 5;
            const nextDev = { ...dev, intervalSec: nextInterval };
            setDevice(nextDev);
            setPollingText('Waiting for Microsoft authorization...');
            schedulePoll(nextDev, nextInterval);
            return;
          }

          stopPolling();
          setDevice(null);
          setError(body.error || 'Microsoft verification failed.');
        } catch {
          if (cancelledRef.current) return;
          setPollingText('Network hiccup — retrying verification...');
          schedulePoll(dev, dev.intervalSec + 2);
        }
      }, delaySec * 1000);
    },
    [onAuthenticated, stopPolling]
  );

  const startDeviceCode = async () => {
    stopPolling();
    setError(null);
    setStarting(true);
    try {
      const res = await fetch('/api/auth/microsoft/device-code', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
      });
      const data = (await res.json().catch(() => ({}))) as {
        userCode?: string;
        deviceCode?: string;
        verificationUri?: string;
        expiresIn?: number;
        interval?: number;
        message?: string;
        error?: string;
      };
      if (!res.ok || !data.deviceCode || !data.userCode || !data.verificationUri) {
        setError(data.error || 'Unable to start official Microsoft sign-in.');
        return;
      }
      if (!data.verificationUri.startsWith('https://')) {
        setError('Invalid verification URL received from Microsoft.');
        return;
      }
      const dev: DeviceCodeState = {
        userCode: data.userCode,
        deviceCode: data.deviceCode,
        verificationUri: data.verificationUri,
        expiresAtMs: Date.now() + (Number(data.expiresIn) || 900) * 1000,
        intervalSec: Math.max(3, Number(data.interval) || 5),
        message: data.message,
      };
      cancelledRef.current = false;
      setDevice(dev);
      setPollingText('Open the verification link and enter the code below.');
      schedulePoll(dev, dev.intervalSec);
    } catch {
      setError('Network error while contacting the Microsoft sign-in endpoint.');
    } finally {
      setStarting(false);
    }
  };

  const handleCancel = () => {
    stopPolling();
    setDevice(null);
    setError(null);
  };

  const handleCopyCode = () => {
    if (!device) return;
    navigator.clipboard.writeText(device.userCode);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1600);
  };

  const formatTimer = (sec: number) => {
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${m}:${String(s).padStart(2, '0')}`;
  };

  return (
    <div className={`space-y-3.5 ${compact ? '' : 'rounded-2xl border border-white/12 bg-[#090c1a]/75 p-4'}`}>
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="font-display text-sm font-bold text-white">{title}</p>
          <p className="mt-0.5 text-xs text-slate-300/80">
            Official OAuth 2.0 Device Code · Xbox Live → Minecraft Services → Ownership check.
          </p>
        </div>
        <span className="shrink-0 font-mono text-[11px] text-sky-300">Official</span>
      </div>

      {statusLoading ? (
        <div className="flex items-center gap-2 py-2 text-xs text-slate-300">
          <Loader2 className="h-4 w-4 animate-spin text-purple-300" />
          Checking Microsoft OAuth configuration...
        </div>
      ) : !statusInfo?.configured ? (
        <div className="rounded-xl border border-amber-300/35 bg-amber-500/10 p-3.5 text-xs leading-relaxed text-amber-100">
          <div className="flex items-start gap-2.5">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-300" />
            <div className="space-y-1.5">
              <p className="font-semibold text-amber-100">
                Microsoft sign-in requires an Azure Client ID
              </p>
              <p className="text-amber-100/85">
                Set <code className="font-mono text-white">MICROSOFT_CLIENT_ID</code> in the server
                environment (or <code className="font-mono text-white">BuildConfig.MICROSOFT_CLIENT_ID</code>{' '}
                in Android Studio / GitHub Actions) to activate real Microsoft OAuth 2.0 sign-in.
                NEXORA never simulates Microsoft login or stores passwords.
              </p>
            </div>
          </div>
        </div>
      ) : device ? (
        <div className="space-y-3 rounded-xl border border-purple-400/40 bg-purple-500/12 p-4">
          <div className="flex items-center justify-between gap-2 text-xs text-purple-100">
            <span className="inline-flex items-center gap-2 font-medium">
              <Loader2 className="h-3.5 w-3.5 animate-spin text-purple-200" />
              {pollingText}
            </span>
            <span className="font-mono nx-tabular text-slate-200">{formatTimer(secondsLeft)}</span>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/15 bg-[#080914] px-4 py-3">
            <div>
              <p className="text-[11px] text-slate-400">One-time verification code</p>
              <p className="font-mono text-xl font-bold tracking-[0.16em] text-white">
                {device.userCode}
              </p>
            </div>
            <button
              type="button"
              onClick={handleCopyCode}
              className="inline-flex min-h-[36px] items-center gap-1.5 rounded-lg border border-white/15 bg-white/10 px-3 text-xs font-semibold text-white hover:bg-white/20"
            >
              {copied ? <Check className="h-3.5 w-3.5 text-emerald-300" /> : <Copy className="h-3.5 w-3.5" />}
              {copied ? 'Copied' : 'Copy'}
            </button>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <a
              href={device.verificationUri}
              target="_blank"
              rel="noopener noreferrer"
              className="nx-play-btn inline-flex min-h-[40px] flex-1 items-center justify-center gap-2 whitespace-nowrap rounded-xl px-4 text-xs font-bold text-white"
            >
              <ExternalLink className="h-3.5 w-3.5" />
              Open Microsoft Verification
            </a>
            <button
              type="button"
              onClick={handleCancel}
              className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl border border-white/15 bg-white/[0.06] px-4 text-xs font-medium text-slate-200 hover:bg-white/12"
            >
              <X className="h-3.5 w-3.5" />
              Cancel
            </button>
          </div>
        </div>
      ) : (
        <button
          type="button"
          onClick={startDeviceCode}
          disabled={starting}
          className="nx-play-btn inline-flex min-h-[44px] w-full items-center justify-center gap-2 whitespace-nowrap rounded-xl px-5 text-xs font-bold text-white disabled:opacity-60"
        >
          {starting ? (
            <Loader2 className="h-4 w-4 animate-spin" />
          ) : (
            <KeyRound className="h-4 w-4" />
          )}
          {starting ? 'Starting Microsoft Sign-In...' : 'Add Microsoft Account'}
        </button>
      )}

      {error && (
        <div className="flex items-start gap-2 rounded-xl border border-rose-400/40 bg-rose-500/12 px-3.5 py-2.5 text-xs text-rose-100">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-rose-300" />
          <span>{error}</span>
        </div>
      )}

      <div className="flex items-start gap-2 text-[11px] text-slate-400">
        <ShieldCheck className="mt-0.5 h-3.5 w-3.5 shrink-0 text-purple-300" />
        <span>
          OAuth tokens stay strictly in server memory on web and in Android Keystore on mobile.
          Browser storage never saves tokens or passwords.
        </span>
      </div>
    </div>
  );
}
