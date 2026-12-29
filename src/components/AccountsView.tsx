import { useState } from 'react';
import {
  Check,
  KeyRound,
  Pencil,
  ShieldCheck,
  Trash2,
  UserCheck,
  UserPlus,
  X,
} from 'lucide-react';
import type { OfflineProfile } from '../types';
import { generateOfflineUuid, validateMinecraftUsername } from '../utils/offlineUuid';

interface AccountsViewProps {
  offlineProfiles: OfflineProfile[];
  activeOfflineId: string | null;
  onCreateOffline: (username: string) => string | null;
  onRenameOffline: (id: string, nextUsername: string) => string | null;
  onSelectOffline: (id: string | null) => void;
  onDeleteOffline: (id: string) => void;
  onNavigateSettings: () => void;
  onNavigateAbout: () => void;
}

export function AccountsView({
  offlineProfiles,
  activeOfflineId,
  onCreateOffline,
  onRenameOffline,
  onSelectOffline,
  onDeleteOffline,
  onNavigateSettings,
  onNavigateAbout,
}: AccountsViewProps) {
  const [newUsername, setNewUsername] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editValue, setEditValue] = useState('');
  const [editError, setEditError] = useState<string | null>(null);

  const trimmedPreview = newUsername.trim();
  const previewError = trimmedPreview ? validateMinecraftUsername(trimmedPreview) : null;
  const previewUuid =
    trimmedPreview && !previewError ? generateOfflineUuid(trimmedPreview) : null;

  const activeOffline = offlineProfiles.find((p) => p.id === activeOfflineId) ?? null;

  const handleCreate = (e: React.FormEvent) => {
    e.preventDefault();
    const err = onCreateOffline(newUsername);
    if (err) {
      setFormError(err);
      return;
    }
    setFormError(null);
    setNewUsername('');
  };

  const startRename = (profile: OfflineProfile) => {
    setEditingId(profile.id);
    setEditValue(profile.username);
    setEditError(null);
  };

  const commitRename = (id: string) => {
    const err = onRenameOffline(id, editValue);
    if (err) {
      setEditError(err);
      return;
    }
    setEditingId(null);
    setEditError(null);
  };

  return (
    <div className="nx-fade-in space-y-5">
      <div>
        <h1 className="font-display text-2xl font-bold tracking-tight text-white">Accounts</h1>
        <p className="mt-1 text-sm text-slate-400">
          Choose between official Microsoft OAuth 2.0 sign-in or local Offline Mode profiles for
          single-player and offline-compatible sessions.
        </p>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Card 1: Official Microsoft Account */}
        <section className="nx-glass flex flex-col justify-between rounded-2xl p-6 lg:col-span-5">
          <div>
            <div className="flex items-center justify-between gap-2">
              <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
                Microsoft Account
              </h2>
              <span className="text-[11px] font-medium text-sky-300">Official OAuth 2.0</span>
            </div>

            <div className="mt-5 flex items-center gap-4">
              <img
                src="/src/assets/images/nexora_player_avatar_1798570325425.jpg"
                alt="Microsoft profile avatar"
                referrerPolicy="no-referrer"
                className="h-16 w-16 rounded-full border-2 border-purple-500/40 object-cover"
              />
              <div className="min-w-0">
                <p className="truncate font-display text-lg font-bold text-white">
                  Not Signed In
                </p>
                <p className="text-xs text-slate-400">
                  Required for verified entitlement &amp; online servers
                </p>
              </div>
            </div>

            <div className="mt-5 space-y-2.5 border-t border-white/10 pt-4 text-xs">
              <div className="flex items-center justify-between">
                <span className="text-slate-400">Status</span>
                <span className="font-mono text-amber-300">Awaiting Android OAuth</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-400">Verification</span>
                <span className="font-mono text-slate-200">Device Code (no password)</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-400">Token Storage</span>
                <span className="font-mono text-purple-300">Keystore AES-256-GCM</span>
              </div>
            </div>
          </div>

          <div className="mt-6 space-y-2.5">
            <button
              type="button"
              onClick={onNavigateAbout}
              className="nx-play-btn inline-flex min-h-[42px] w-full items-center justify-center gap-2 whitespace-nowrap rounded-xl px-4 py-2 text-xs font-semibold text-white"
            >
              <KeyRound className="h-4 w-4" />
              Microsoft Login Setup (Android)
            </button>
            <div className="flex gap-2">
              {activeOffline && (
                <button
                  type="button"
                  onClick={() => onSelectOffline(null)}
                  className="inline-flex min-h-[38px] flex-1 items-center justify-center whitespace-nowrap rounded-xl border border-white/15 bg-[#15192E] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-purple-400/50"
                >
                  Clear Active Mode
                </button>
              )}
              <button
                type="button"
                onClick={onNavigateSettings}
                className="inline-flex min-h-[38px] flex-1 items-center justify-center whitespace-nowrap rounded-xl border border-white/15 bg-[#15192E] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-purple-400/50"
              >
                Runtime Settings
              </button>
            </div>
          </div>
        </section>

        {/* Card 2: Offline Account (Local Only) */}
        <section className="nx-panel flex flex-col gap-5 rounded-2xl p-6 lg:col-span-7">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
                Offline Account
              </h2>
              <p className="mt-0.5 text-xs text-slate-400">
                Local-only identity for single-player. Not a verified Microsoft account.
              </p>
            </div>
            <span className="text-[11px] font-medium text-purple-300">
              {offlineProfiles.length} saved locally
            </span>
          </div>

          {/* Create Offline Profile Form */}
          <form onSubmit={handleCreate} className="space-y-3 rounded-xl bg-[#0B0E1A] p-4">
            <div className="flex flex-col gap-2.5 sm:flex-row">
              <input
                type="text"
                value={newUsername}
                onChange={(e) => {
                  setNewUsername(e.target.value);
                  setFormError(null);
                }}
                maxLength={16}
                placeholder="Offline username (3–16 chars, A–Z, 0–9, _)"
                className="flex-1 rounded-xl border border-white/10 bg-[#121629] px-3.5 py-2.5 font-mono text-sm text-white placeholder:text-slate-500 focus:border-purple-500 focus:outline-none"
              />
              <button
                type="submit"
                className="nx-play-btn inline-flex min-h-[42px] shrink-0 items-center justify-center gap-2 whitespace-nowrap rounded-xl px-5 py-2 text-xs font-semibold text-white"
              >
                <UserPlus className="h-4 w-4" />
                Create Profile
              </button>
            </div>

            {formError ? (
              <p className="text-xs text-rose-400">{formError}</p>
            ) : previewError ? (
              <p className="text-xs text-amber-300">{previewError}</p>
            ) : trimmedPreview && previewUuid ? (
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-400">
                <span>
                  Preview: <strong className="font-mono text-white">{trimmedPreview}</strong>
                </span>
                <span className="font-mono text-[11px] text-purple-300">{previewUuid}</span>
              </div>
            ) : (
              <p className="text-[11px] text-slate-500">
                Generates a consistent local UUID v3 (OfflinePlayer:&lt;name&gt;) saved only on
                this device.
              </p>
            )}
          </form>

          {/* Saved Offline Profiles List */}
          <div className="space-y-2.5">
            {offlineProfiles.length === 0 ? (
              <div className="rounded-xl border border-dashed border-white/10 px-4 py-6 text-center text-xs text-slate-400">
                No offline profiles yet. Enter a Minecraft username above to create one.
              </div>
            ) : (
              offlineProfiles.map((profile) => {
                const isActive = profile.id === activeOfflineId;
                const isEditing = editingId === profile.id;
                return (
                  <div
                    key={profile.id}
                    className={`rounded-xl border p-3.5 transition-colors ${
                      isActive
                        ? 'border-purple-500 bg-purple-500/12'
                        : 'border-white/10 bg-[#0B0E1A]'
                    }`}
                  >
                    {isEditing ? (
                      <div className="space-y-2">
                        <div className="flex flex-col gap-2 sm:flex-row">
                          <input
                            type="text"
                            value={editValue}
                            onChange={(e) => {
                              setEditValue(e.target.value);
                              setEditError(null);
                            }}
                            maxLength={16}
                            className="flex-1 rounded-lg border border-purple-400/60 bg-[#121629] px-3 py-1.5 font-mono text-sm text-white focus:outline-none"
                          />
                          <div className="flex gap-1.5">
                            <button
                              type="button"
                              onClick={() => commitRename(profile.id)}
                              className="inline-flex min-h-[34px] items-center gap-1 rounded-lg bg-purple-600 px-3 py-1 text-xs font-semibold text-white hover:bg-purple-500"
                            >
                              <Check className="h-3.5 w-3.5" />
                              Save
                            </button>
                            <button
                              type="button"
                              onClick={() => setEditingId(null)}
                              className="inline-flex min-h-[34px] items-center gap-1 rounded-lg border border-white/15 px-2.5 py-1 text-xs text-slate-300 hover:text-white"
                            >
                              <X className="h-3.5 w-3.5" />
                              Cancel
                            </button>
                          </div>
                        </div>
                        {editError && <p className="text-xs text-rose-400">{editError}</p>}
                      </div>
                    ) : (
                      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                        <div className="min-w-0">
                          <div className="flex items-center gap-2">
                            <p className="truncate font-mono text-sm font-bold text-white">
                              {profile.username}
                            </p>
                            <span className="text-[11px] font-medium text-purple-300">
                              {isActive ? 'Active · Offline Local' : 'Offline Local'}
                            </span>
                          </div>
                          <p className="mt-0.5 truncate font-mono text-[11px] text-slate-500">
                            UUID: {profile.uuid}
                          </p>
                        </div>

                        <div className="flex shrink-0 flex-wrap items-center gap-1.5">
                          <button
                            type="button"
                            onClick={() => onSelectOffline(profile.id)}
                            className={`inline-flex min-h-[34px] items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1 text-xs font-semibold transition-colors ${
                              isActive
                                ? 'bg-purple-600 text-white'
                                : 'border border-purple-500/40 bg-purple-500/15 text-purple-200 hover:bg-purple-500/25'
                            }`}
                          >
                            <UserCheck className="h-3.5 w-3.5" />
                            {isActive ? 'Selected' : 'Select Profile'}
                          </button>
                          <button
                            type="button"
                            onClick={() => startRename(profile)}
                            aria-label={`Rename ${profile.username}`}
                            className="inline-flex h-[34px] w-[34px] items-center justify-center rounded-lg border border-white/10 text-slate-300 hover:border-purple-400/50 hover:text-white"
                          >
                            <Pencil className="h-3.5 w-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() => onDeleteOffline(profile.id)}
                            aria-label={`Delete ${profile.username}`}
                            className="inline-flex h-[34px] w-[34px] items-center justify-center rounded-lg border border-white/10 text-rose-400 hover:border-rose-400/60 hover:bg-rose-500/10"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        </div>
                      </div>
                    )}
                  </div>
                );
              })
            )}
          </div>

          <div className="flex items-start gap-2.5 border-t border-white/10 pt-4 text-xs text-slate-400">
            <ShieldCheck className="mt-0.5 h-4 w-4 shrink-0 text-purple-400" />
            <span>
              Offline profiles stay strictly in local device storage and never contact external
              servers or bypass Minecraft premium server authentication.
            </span>
          </div>
        </section>
      </div>
    </div>
  );
}
