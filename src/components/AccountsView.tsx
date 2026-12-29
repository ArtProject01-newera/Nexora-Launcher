import { useState } from 'react';
import {
  Check,
  Copy,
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

/** Lightweight deterministic 8x8 voxel head preview seeded from profile UUID */
function VoxelSkinHead({ seed, size = 44 }: { seed: string; size?: number }) {
  const clean = seed.replace(/-/g, '').padEnd(16, 'a');
  const hue = (parseInt(clean.slice(0, 2), 16) * 1.4) % 360;
  const hairColor = `hsl(${Math.round(hue)}, 48%, 34%)`;
  const hairDark = `hsl(${Math.round(hue)}, 52%, 24%)`;
  const skinBase = '#d6b08c';
  const skinShade = '#c19670';
  const eyeColor = `hsl(${Math.round((hue + 140) % 360)}, 68%, 56%)`;

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 8 8"
      shapeRendering="crispEdges"
      className="shrink-0 rounded-xl border border-purple-500/35 bg-[#12162b]"
      aria-hidden="true"
    >
      <rect width="8" height="8" fill={skinBase} />
      {/* Hair cap */}
      <rect x="0" y="0" width="8" height="2" fill={hairColor} />
      <rect x="0" y="2" width="1" height="2" fill={hairDark} />
      <rect x="7" y="2" width="1" height="2" fill={hairDark} />
      <rect x="1" y="1" width="2" height="1" fill={hairDark} />
      <rect x="5" y="1" width="2" height="1" fill={hairDark} />
      {/* Eyes */}
      <rect x="1" y="4" width="1" height="1" fill="#f8fafc" />
      <rect x="2" y="4" width="1" height="1" fill={eyeColor} />
      <rect x="5" y="4" width="1" height="1" fill={eyeColor} />
      <rect x="6" y="4" width="1" height="1" fill="#f8fafc" />
      {/* Nose & mouth */}
      <rect x="3" y="5" width="2" height="1" fill={skinShade} />
      <rect x="3" y="6" width="2" height="1" fill="#8b5a3c" />
    </svg>
  );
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
  const [copiedId, setCopiedId] = useState<string | null>(null);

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

  const copyUuid = (id: string, uuid: string) => {
    navigator.clipboard.writeText(uuid);
    setCopiedId(id);
    window.setTimeout(() => setCopiedId((prev) => (prev === id ? null : prev)), 1600);
  };

  return (
    <div className="nx-fade-in space-y-4">
      <div>
        <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
          Player <span className="text-[var(--nx-accent-bright)]">Accounts</span>
        </h1>
        <p className="mt-1 text-sm text-slate-400">
          Manage official Microsoft OAuth 2.0 authentication and local Offline Mode profiles.
        </p>
      </div>

      {/* Active Profile Summary Banner */}
      <section className="nx-glass flex flex-col justify-between gap-4 rounded-2xl p-5 sm:flex-row sm:items-center">
        <div className="flex min-w-0 items-center gap-4">
          {activeOffline ? (
            <VoxelSkinHead seed={activeOffline.uuid} size={56} />
          ) : (
            <img
              src="/src/assets/images/nexora_player_avatar_1798570325425.jpg"
              alt="Default player avatar"
              referrerPolicy="no-referrer"
              className="h-14 w-14 shrink-0 rounded-xl border border-purple-500/45 object-cover"
            />
          )}
          <div className="min-w-0">
            <p className="text-[11px] font-medium text-purple-300">
              {activeOffline ? 'Active Offline Profile' : 'No Active Session'}
            </p>
            <p className="truncate font-display text-xl font-extrabold text-white">
              {activeOffline ? activeOffline.username : 'Not Signed In'}
            </p>
            <p className="truncate font-mono text-xs text-slate-400">
              {activeOffline
                ? `UUID ${activeOffline.uuid}`
                : 'Select an offline profile or configure Microsoft OAuth on Android'}
            </p>
          </div>
        </div>
        <div className="flex shrink-0 flex-wrap items-center gap-2">
          {activeOffline && (
            <button
              type="button"
              onClick={() => onSelectOffline(null)}
              className="inline-flex min-h-[38px] items-center rounded-xl border border-white/15 bg-[#151a31] px-3.5 py-1.5 text-xs font-medium text-slate-200 hover:border-purple-400/50"
            >
              Sign Out Local
            </button>
          )}
          <button
            type="button"
            onClick={onNavigateSettings}
            className="inline-flex min-h-[38px] items-center rounded-xl border border-purple-500/40 bg-purple-500/15 px-3.5 py-1.5 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
          >
            Runtime Settings
          </button>
        </div>
      </section>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Microsoft OAuth 2.0 Card */}
        <section className="nx-panel flex flex-col justify-between rounded-2xl p-5 sm:p-6 lg:col-span-5">
          <div>
            <div className="flex items-center justify-between gap-2">
              <h2 className="font-display text-sm font-bold text-white">Microsoft Account</h2>
              <span className="font-mono text-[11px] text-sky-300">OAuth 2.0 Device Code</span>
            </div>
            <p className="mt-2 text-xs leading-relaxed text-slate-400">
              Official Xbox Live &amp; Minecraft entitlement sign-in runs natively in the Android
              app via <code className="text-purple-300">MicrosoftAuthManager.java</code> with no
              passwords stored by NEXORA.
            </p>

            <dl className="mt-5 divide-y divide-white/[0.07] text-xs">
              <div className="flex items-center justify-between py-2.5">
                <dt className="text-slate-400">Auth Status</dt>
                <dd className="font-mono text-amber-300">Android APK required</dd>
              </div>
              <div className="flex items-center justify-between py-2.5">
                <dt className="text-slate-400">Token Encryption</dt>
                <dd className="font-mono text-purple-300">Keystore AES-256-GCM</dd>
              </div>
              <div className="flex items-center justify-between py-2.5">
                <dt className="text-slate-400">Multiplayer Servers</dt>
                <dd className="font-mono text-slate-200">Verified entitlement</dd>
              </div>
            </dl>
          </div>

          <button
            type="button"
            onClick={onNavigateAbout}
            className="nx-play-btn mt-6 inline-flex min-h-[42px] w-full items-center justify-center gap-2 whitespace-nowrap rounded-xl px-4 py-2 text-xs font-bold text-white"
          >
            <KeyRound className="h-4 w-4" />
            View Azure OAuth Setup Guide
          </button>
        </section>

        {/* Local Offline Profiles */}
        <section className="nx-panel flex flex-col gap-4 rounded-2xl p-5 sm:p-6 lg:col-span-7">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="font-display text-sm font-bold text-white">Offline Local Profiles</h2>
              <p className="mt-0.5 text-xs text-slate-400">
                Single-player and offline-compatible sessions stored strictly on this device.
              </p>
            </div>
            <span className="font-mono text-[11px] nx-tabular text-purple-300">
              {offlineProfiles.length} saved
            </span>
          </div>

          {/* Add Form */}
          <form onSubmit={handleCreate} className="space-y-3 rounded-xl bg-[#090c1a] p-4">
            <div className="flex flex-col gap-2.5 sm:flex-row">
              <div className="flex flex-1 items-center gap-2.5">
                {previewUuid ? (
                  <VoxelSkinHead seed={previewUuid} size={40} />
                ) : null}
                <input
                  type="text"
                  value={newUsername}
                  onChange={(e) => {
                    setNewUsername(e.target.value);
                    setFormError(null);
                  }}
                  maxLength={16}
                  placeholder="Username (3–16 chars: A–Z, 0–9, _)"
                  className="nx-input w-full rounded-xl px-3.5 py-2.5 font-mono text-sm placeholder:text-slate-500"
                />
              </div>
              <button
                type="submit"
                className="nx-play-btn inline-flex min-h-[42px] shrink-0 items-center justify-center gap-2 whitespace-nowrap rounded-xl px-5 py-2 text-xs font-bold text-white"
              >
                <UserPlus className="h-4 w-4" />
                Create Profile
              </button>
            </div>

            {formError ? (
              <p className="text-xs text-rose-400">{formError}</p>
            ) : previewError ? (
              <p className="text-xs text-amber-300">{previewError}</p>
            ) : previewUuid ? (
              <p className="truncate font-mono text-[11px] text-purple-300">
                Generated UUID v3: {previewUuid}
              </p>
            ) : (
              <p className="text-[11px] text-slate-500">
                Deterministic UUID v3 preview generated from <code>OfflinePlayer:&lt;name&gt;</code>.
              </p>
            )}
          </form>

          {/* List */}
          <div className="space-y-2.5">
            {offlineProfiles.length === 0 ? (
              <div className="rounded-xl border border-dashed border-white/10 px-4 py-8 text-center text-xs text-slate-400">
                No offline accounts saved yet. Add a username above to create your first profile.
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
                        ? 'border-purple-500/70 bg-purple-500/12'
                        : 'border-white/[0.08] bg-[#0b0e1e]'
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
                            className="nx-input flex-1 rounded-lg px-3 py-1.5 font-mono text-sm"
                          />
                          <div className="flex gap-1.5">
                            <button
                              type="button"
                              onClick={() => commitRename(profile.id)}
                              className="inline-flex min-h-[34px] items-center gap-1 rounded-lg bg-[var(--nx-accent)] px-3 py-1 text-xs font-semibold text-white"
                            >
                              <Check className="h-3.5 w-3.5" />
                              Save
                            </button>
                            <button
                              type="button"
                              onClick={() => setEditingId(null)}
                              className="inline-flex min-h-[34px] items-center gap-1 rounded-lg border border-white/15 px-2.5 py-1 text-xs text-slate-300"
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
                        <div className="flex min-w-0 items-center gap-3">
                          <VoxelSkinHead seed={profile.uuid} size={42} />
                          <div className="min-w-0">
                            <div className="flex items-center gap-2">
                              <p className="truncate font-mono text-sm font-bold text-white">
                                {profile.username}
                              </p>
                              <span className="text-[11px] font-medium text-purple-300">
                                {isActive ? 'Active' : 'Offline'}
                              </span>
                            </div>
                            <p className="truncate font-mono text-[11px] text-slate-500">
                              {profile.uuid}
                            </p>
                          </div>
                        </div>

                        <div className="flex shrink-0 flex-wrap items-center gap-1.5">
                          <button
                            type="button"
                            onClick={() => onSelectOffline(profile.id)}
                            className={`inline-flex min-h-[34px] items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1 text-xs font-semibold transition-colors ${
                              isActive
                                ? 'bg-[var(--nx-accent)] text-white'
                                : 'border border-purple-500/40 bg-purple-500/15 text-purple-200 hover:bg-purple-500/25'
                            }`}
                          >
                            <UserCheck className="h-3.5 w-3.5" />
                            {isActive ? 'Selected' : 'Use'}
                          </button>
                          <button
                            type="button"
                            onClick={() => copyUuid(profile.id, profile.uuid)}
                            aria-label={`Copy UUID for ${profile.username}`}
                            className="inline-flex h-[34px] w-[34px] items-center justify-center rounded-lg border border-white/10 text-slate-300 hover:border-purple-400/50 hover:text-white"
                          >
                            {copiedId === profile.id ? (
                              <Check className="h-3.5 w-3.5 text-emerald-400" />
                            ) : (
                              <Copy className="h-3.5 w-3.5" />
                            )}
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

          <div className="flex items-start gap-2.5 border-t border-white/[0.07] pt-3.5 text-xs text-slate-400">
            <ShieldCheck className="mt-0.5 h-4 w-4 shrink-0 text-purple-400" />
            <span>
              Local offline accounts never send credentials externally and never bypass premium
              server authentication.
            </span>
          </div>
        </section>
      </div>
    </div>
  );
}
