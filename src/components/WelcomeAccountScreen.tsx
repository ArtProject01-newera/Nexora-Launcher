import { useState } from 'react';
import { ArrowRight, KeyRound, ShieldCheck, UserPlus } from 'lucide-react';
import type { MicrosoftAccountProfile } from '../types';
import { generateOfflineUuid, validateMinecraftUsername } from '../utils/offlineUuid';
import { MicrosoftAuthPanel } from './MicrosoftAuthPanel';
import { VoxelSkinHead } from './VoxelSkinHead';

interface WelcomeAccountScreenProps {
  onMicrosoftAuthenticated: (profile: MicrosoftAccountProfile) => void;
  onCreateOffline: (username: string) => string | null;
}

export function WelcomeAccountScreen({
  onMicrosoftAuthenticated,
  onCreateOffline,
}: WelcomeAccountScreenProps) {
  const [selectedMode, setSelectedMode] = useState<'choose' | 'microsoft' | 'offline'>('choose');
  const [username, setUsername] = useState('');
  const [formError, setFormError] = useState<string | null>(null);

  const trimmed = username.trim();
  const previewErr = trimmed ? validateMinecraftUsername(trimmed) : null;
  const previewUuid = trimmed && !previewErr ? generateOfflineUuid(trimmed) : null;

  const handleOfflineSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const err = onCreateOffline(username);
    if (err) {
      setFormError(err);
      return;
    }
    setFormError(null);
    setUsername('');
  };

  return (
    <div className="relative flex min-h-screen items-center justify-center overflow-hidden bg-[var(--nx-canvas)] px-4 py-8 text-[var(--nx-text)]">
      <div className="nx-aurora-bg" aria-hidden="true" />

      <div className="nx-glass relative z-10 w-full max-w-2xl rounded-[28px] p-6 sm:p-8">
        {/* Branding Header */}
        <div className="flex flex-col items-center text-center">
          <img
            src="/src/assets/images/nexora_logo_symbol.png"
            alt="NEXORA Launcher"
            referrerPolicy="no-referrer"
            className="h-14 w-14 object-contain drop-shadow-[0_0_20px_rgba(139,53,255,0.5)]"
          />
          <h1 className="mt-4 font-display text-2xl font-extrabold tracking-tight text-white sm:text-3xl">
            Welcome to NEX<span className="text-[var(--nx-accent-bright)]">ORA</span>
          </h1>
          <p className="mt-2 max-w-md text-sm text-slate-300/85">
            Add a Minecraft account to get started. No NEXORA registration or password is required.
          </p>
        </div>

        {/* Account Mode Choices */}
        {selectedMode === 'choose' && (
          <div className="mt-7 grid grid-cols-1 gap-3.5 sm:grid-cols-2">
            <button
              type="button"
              onClick={() => setSelectedMode('microsoft')}
              className="nx-panel group flex flex-col justify-between gap-4 rounded-2xl border border-purple-400/35 bg-purple-500/10 p-5 text-left transition-all hover:border-purple-300/70 hover:bg-purple-500/18"
            >
              <div className="space-y-2.5">
                <span className="inline-flex h-10 w-10 items-center justify-center rounded-xl bg-gradient-to-br from-[#8B35FF] to-[#38BDF8] text-white shadow-lg shadow-purple-900/40">
                  <KeyRound className="h-5 w-5" />
                </span>
                <div>
                  <p className="font-display text-base font-bold text-white">Add Microsoft Account</p>
                  <p className="mt-1 text-xs leading-relaxed text-slate-300/85">
                    Official OAuth sign-in for Minecraft: Java Edition, Xbox Live verification, and
                    online multiplayer servers.
                  </p>
                </div>
              </div>
              <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-purple-200 transition-transform group-hover:translate-x-0.5">
                Continue with Microsoft
                <ArrowRight className="h-3.5 w-3.5" />
              </span>
            </button>

            <button
              type="button"
              onClick={() => setSelectedMode('offline')}
              className="nx-panel group flex flex-col justify-between gap-4 rounded-2xl p-5 text-left transition-all hover:border-white/35 hover:bg-white/[0.1]"
            >
              <div className="space-y-2.5">
                <span className="inline-flex h-10 w-10 items-center justify-center rounded-xl border border-white/20 bg-white/10 text-slate-100">
                  <UserPlus className="h-5 w-5" />
                </span>
                <div>
                  <p className="font-display text-base font-bold text-white">Add Offline Account</p>
                  <p className="mt-1 text-xs leading-relaxed text-slate-300/85">
                    Local-only profile for single-player and offline worlds. Generates a local UUID
                    v3 without verifying game ownership.
                  </p>
                </div>
              </div>
              <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-200 transition-transform group-hover:translate-x-0.5">
                Create Local Profile
                <ArrowRight className="h-3.5 w-3.5" />
              </span>
            </button>
          </div>
        )}

        {/* Official Microsoft Device Code Flow */}
        {selectedMode === 'microsoft' && (
          <div className="mt-6 space-y-4">
            <MicrosoftAuthPanel
              title="Add Microsoft Account"
              onAuthenticated={onMicrosoftAuthenticated}
            />
            <div className="flex items-center justify-between gap-3">
              <button
                type="button"
                onClick={() => setSelectedMode('choose')}
                className="text-xs font-medium text-slate-300 hover:text-white"
              >
                ← Back to account options
              </button>
              <button
                type="button"
                onClick={() => setSelectedMode('offline')}
                className="text-xs font-semibold text-purple-200 hover:text-purple-100"
              >
                Use Offline Account instead →
              </button>
            </div>
          </div>
        )}

        {/* Local Offline Profile Form */}
        {selectedMode === 'offline' && (
          <form onSubmit={handleOfflineSubmit} className="mt-6 space-y-4">
            <div className="rounded-2xl border border-white/12 bg-[#090c1a]/75 p-4 sm:p-5">
              <p className="font-display text-sm font-bold text-white">Create Offline Profile</p>
              <p className="mt-0.5 text-xs text-slate-300/80">
                Offline accounts work locally only and cannot join online-mode premium servers.
              </p>

              <div className="mt-4 flex items-center gap-3">
                {previewUuid ? <VoxelSkinHead seed={previewUuid} size={46} /> : null}
                <input
                  type="text"
                  value={username}
                  onChange={(e) => {
                    setUsername(e.target.value);
                    setFormError(null);
                  }}
                  maxLength={16}
                  autoFocus
                  placeholder="Minecraft username (3–16 chars: A–Z, 0–9, _)"
                  className="nx-input w-full rounded-xl px-4 py-3 font-mono text-sm placeholder:text-slate-500"
                />
              </div>

              {formError ? (
                <p className="mt-2.5 text-xs text-rose-400">{formError}</p>
              ) : previewErr ? (
                <p className="mt-2.5 text-xs text-amber-300">{previewErr}</p>
              ) : previewUuid ? (
                <p className="mt-2.5 truncate font-mono text-[11px] text-purple-300">
                  Local UUID v3: {previewUuid}
                </p>
              ) : null}

              <button
                type="submit"
                disabled={Boolean(previewErr) || !trimmed}
                className="nx-play-btn mt-4 inline-flex min-h-[44px] w-full items-center justify-center gap-2 rounded-xl px-5 text-xs font-bold text-white disabled:opacity-50"
              >
                <UserPlus className="h-4 w-4" />
                Continue with Offline Account
              </button>
            </div>

            <div className="flex items-center justify-between gap-3">
              <button
                type="button"
                onClick={() => setSelectedMode('choose')}
                className="text-xs font-medium text-slate-300 hover:text-white"
              >
                ← Back to account options
              </button>
              <button
                type="button"
                onClick={() => setSelectedMode('microsoft')}
                className="text-xs font-semibold text-purple-200 hover:text-purple-100"
              >
                Use Microsoft Account instead →
              </button>
            </div>
          </form>
        )}

        <div className="mt-6 flex items-start gap-2.5 border-t border-white/10 pt-4 text-[11px] text-slate-400">
          <ShieldCheck className="mt-0.5 h-4 w-4 shrink-0 text-purple-300" />
          <span>
            You can switch, add, re-authenticate, or remove accounts anytime from the Accounts page.
          </span>
        </div>
      </div>
    </div>
  );
}
