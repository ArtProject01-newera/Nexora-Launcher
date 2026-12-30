import { useRef, useState } from 'react';
import {
  AlertTriangle,
  Check,
  Copy,
  Download,
  KeyRound,
  LogOut,
  Pencil,
  Plus,
  RefreshCw,
  ShieldCheck,
  Star,
  Trash2,
  Upload,
  UserCheck,
  UserPlus,
  X,
} from 'lucide-react';
import type { CapePresetId, MicrosoftAccountProfile, OfflineProfile } from '../types';
import { generateOfflineUuid, validateMinecraftUsername } from '../utils/offlineUuid';
import { downloadJsonFile } from '../utils/storage';
import { MicrosoftAuthPanel } from './MicrosoftAuthPanel';
import { VoxelSkinHead } from './VoxelSkinHead';

const CAPE_OPTIONS: Array<{ id: CapePresetId; label: string; gradient: string }> = [
  { id: 'none', label: 'None', gradient: 'from-slate-700 to-slate-800' },
  { id: 'nexora_prism', label: 'NEXORA Prism', gradient: 'from-[#8B35FF] via-[#B66BFF] to-[#38BDF8]' },
  { id: 'violet_crest', label: 'Violet Crest', gradient: 'from-[#4C1D95] via-[#7C3AED] to-[#C084FC]' },
  { id: 'aurora_wing', label: 'Aurora Wing', gradient: 'from-[#0EA5E9] via-[#6366F1] to-[#A855F7]' },
  { id: 'obsidian', label: 'Obsidian', gradient: 'from-[#111426] via-[#2B1D4A] to-[#080914]' },
];

const NAME_COLOR_OPTIONS = [
  { label: 'White', value: '#FFFFFF' },
  { label: 'NEXORA Purple', value: '#B66BFF' },
  { label: 'Cyan Glow', value: '#38BDF8' },
  { label: 'Emerald', value: '#34D399' },
  { label: 'Amber', value: '#FBBF24' },
];

export interface ActiveAccountRef {
  mode: 'microsoft' | 'offline';
  id: string;
}

interface AccountsViewProps {
  microsoftProfiles: MicrosoftAccountProfile[];
  offlineProfiles: OfflineProfile[];
  activeAccountRef: ActiveAccountRef | null;
  launchNotice?: string | null;
  onDismissLaunchNotice?: () => void;
  onSelectAccount: (ref: ActiveAccountRef | null) => void;
  onMicrosoftAuthenticated: (profile: MicrosoftAccountProfile) => void;
  onRefreshMicrosoftSession: (id: string) => Promise<string | null>;
  onLogoutMicrosoft: (id: string) => void;
  onDeleteMicrosoft: (id: string) => void;
  onCreateOffline: (username: string) => string | null;
  onRenameOffline: (id: string, nextUsername: string) => string | null;
  onUpdateOffline: (id: string, patch: Partial<OfflineProfile>) => void;
  onImportOffline: (profiles: OfflineProfile[]) => number;
  onDeleteOffline: (id: string) => void;
  onNavigateSettings: () => void;
}

function getMsStatusBadge(profile: MicrosoftAccountProfile): { label: string; className: string } {
  const isExpiredByTime = Boolean(
    profile.expiresAt && new Date(profile.expiresAt).getTime() <= Date.now()
  );
  if (profile.authState === 'authenticated' && profile.sessionId && !isExpiredByTime) {
    return {
      label: 'Authenticated',
      className: 'text-emerald-300',
    };
  }
  if (profile.authState === 'expired' || isExpiredByTime) {
    return {
      label: 'Expired',
      className: 'text-amber-300',
    };
  }
  return {
    label: 'Re-auth Required',
    className: 'text-amber-300',
  };
}

export function AccountsView({
  microsoftProfiles,
  offlineProfiles,
  activeAccountRef,
  launchNotice,
  onDismissLaunchNotice,
  onSelectAccount,
  onMicrosoftAuthenticated,
  onRefreshMicrosoftSession,
  onLogoutMicrosoft,
  onDeleteMicrosoft,
  onCreateOffline,
  onRenameOffline,
  onUpdateOffline,
  onImportOffline,
  onDeleteOffline,
  onNavigateSettings,
}: AccountsViewProps) {
  const [addPanelOpen, setAddPanelOpen] = useState(
    microsoftProfiles.length === 0 && offlineProfiles.length === 0
  );
  const [addTab, setAddTab] = useState<'microsoft' | 'offline'>('microsoft');
  const [reauthOpenForId, setReauthOpenForId] = useState<string | null>(null);
  const [refreshingId, setRefreshingId] = useState<string | null>(null);
  const [confirmRemoveKey, setConfirmRemoveKey] = useState<string | null>(null);

  const [newUsername, setNewUsername] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editValue, setEditValue] = useState('');
  const [editError, setEditError] = useState<string | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [ioNotice, setIoNotice] = useState<string | null>(null);

  const importRef = useRef<HTMLInputElement | null>(null);
  const skinRef = useRef<HTMLInputElement | null>(null);

  const trimmedPreview = newUsername.trim();
  const previewError = trimmedPreview ? validateMinecraftUsername(trimmedPreview) : null;
  const previewUuid =
    trimmedPreview && !previewError ? generateOfflineUuid(trimmedPreview) : null;

  const activeMs =
    activeAccountRef?.mode === 'microsoft'
      ? microsoftProfiles.find((p) => p.id === activeAccountRef.id) ?? null
      : null;
  const activeOffline =
    activeAccountRef?.mode === 'offline'
      ? offlineProfiles.find((p) => p.id === activeAccountRef.id) ?? null
      : null;

  const totalAccounts = microsoftProfiles.length + offlineProfiles.length;

  const handleCreateOffline = (e: React.FormEvent) => {
    e.preventDefault();
    const err = onCreateOffline(newUsername);
    if (err) {
      setFormError(err);
      return;
    }
    setFormError(null);
    setNewUsername('');
    setAddPanelOpen(false);
  };

  const handleMsSuccess = (profile: MicrosoftAccountProfile) => {
    onMicrosoftAuthenticated(profile);
    setAddPanelOpen(false);
    setReauthOpenForId(null);
    setIoNotice(`Verified Microsoft account ${profile.username}.`);
  };

  const handleRefreshMs = async (profile: MicrosoftAccountProfile) => {
    if (!profile.sessionId) {
      setReauthOpenForId(profile.id);
      return;
    }
    setRefreshingId(profile.id);
    const err = await onRefreshMicrosoftSession(profile.id);
    setRefreshingId(null);
    if (err) {
      setIoNotice(err);
      setReauthOpenForId(profile.id);
    } else {
      setIoNotice(`Refreshed Microsoft session for ${profile.username}.`);
    }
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

  const copyUuid = (key: string, uuid: string) => {
    navigator.clipboard.writeText(uuid);
    setCopiedId(key);
    window.setTimeout(() => setCopiedId((prev) => (prev === key ? null : prev)), 1600);
  };

  const handleExportProfiles = () => {
    downloadJsonFile('nexora-offline-profiles.json', {
      schemaVersion: 1,
      exportedAt: new Date().toISOString(),
      note: 'Offline profiles only — Microsoft OAuth tokens and passwords are never exported.',
      profiles: offlineProfiles,
    });
    setIoNotice(`Exported ${offlineProfiles.length} offline profile(s).`);
  };

  const handleImportJson = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const parsed = JSON.parse(await file.text()) as { profiles?: OfflineProfile[] } | OfflineProfile[];
      const list = Array.isArray(parsed)
        ? parsed
        : Array.isArray(parsed.profiles)
          ? parsed.profiles
          : [];
      const count = onImportOffline(list);
      setIoNotice(
        count > 0 ? `Imported ${count} profile(s) from ${file.name}.` : 'No new valid profiles found.'
      );
    } catch {
      setIoNotice(`Failed to parse ${file.name}. Expected JSON export.`);
    } finally {
      e.target.value = '';
    }
  };

  const handleSkinUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file || !activeOffline) return;
    if (file.size > 256 * 1024) {
      setIoNotice('Skin image must be under 256 KB.');
      e.target.value = '';
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        onUpdateOffline(activeOffline.id, { skinDataUrl: reader.result });
        setIoNotice(`Updated local skin preview for ${activeOffline.username}.`);
      }
    };
    reader.readAsDataURL(file);
    e.target.value = '';
  };

  const activeMsBadge = activeMs ? getMsStatusBadge(activeMs) : null;

  return (
    <div className="nx-fade-in space-y-4">
      {/* Header Row */}
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
            Minecraft <span className="text-[var(--nx-accent-bright)]">Accounts</span>
          </h1>
          <p className="mt-1 text-sm text-slate-300/80">
            Manage official Microsoft accounts and local offline profiles. No NEXORA login required.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input
            ref={importRef}
            type="file"
            accept=".json"
            onChange={handleImportJson}
            className="hidden"
          />
          <button
            type="button"
            onClick={() => importRef.current?.click()}
            className="nx-panel inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-3.5 text-xs font-semibold text-slate-100 hover:border-purple-300/50"
          >
            <Upload className="h-3.5 w-3.5" />
            Import Offline
          </button>
          <button
            type="button"
            onClick={handleExportProfiles}
            disabled={offlineProfiles.length === 0}
            className="nx-panel inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-3.5 text-xs font-semibold text-slate-100 hover:border-purple-300/50 disabled:opacity-40"
          >
            <Download className="h-3.5 w-3.5" />
            Export Offline
          </button>
          <button
            type="button"
            onClick={() => setAddPanelOpen((v) => !v)}
            className="nx-play-btn inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-4 text-xs font-bold text-white"
          >
            <Plus className="h-3.5 w-3.5" />
            Add Account
          </button>
        </div>
      </div>

      {/* Launch Protection Notice */}
      {launchNotice && (
        <div className="flex items-start justify-between gap-3 rounded-xl border border-amber-300/40 bg-amber-500/12 px-4 py-3 text-xs text-amber-100">
          <div className="flex items-start gap-2.5">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-300" />
            <span>{launchNotice}</span>
          </div>
          {onDismissLaunchNotice && (
            <button
              type="button"
              onClick={onDismissLaunchNotice}
              aria-label="Dismiss notice"
              className="rounded-lg p-0.5 text-amber-200 hover:bg-white/10"
            >
              <X className="h-4 w-4" />
            </button>
          )}
        </div>
      )}

      {ioNotice && (
        <div className="flex items-center justify-between gap-3 rounded-xl border border-purple-300/35 bg-purple-500/15 px-4 py-2.5 text-xs text-purple-100">
          <span>{ioNotice}</span>
          <button
            type="button"
            onClick={() => setIoNotice(null)}
            aria-label="Dismiss message"
            className="rounded p-0.5 text-purple-200 hover:bg-white/10"
          >
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      )}

      {/* Active Account Summary Card */}
      <section className="nx-glass flex flex-col gap-4 rounded-[24px] p-5">
        <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
          <div className="flex min-w-0 items-center gap-4">
            {activeMs?.skinUrl ? (
              <img
                src={activeMs.skinUrl}
                alt={activeMs.username}
                referrerPolicy="no-referrer"
                className="h-14 w-14 shrink-0 rounded-xl border border-emerald-400/45 object-cover"
              />
            ) : activeMs ? (
              <VoxelSkinHead seed={activeMs.uuid} size={56} />
            ) : activeOffline?.skinDataUrl ? (
              <img
                src={activeOffline.skinDataUrl}
                alt={activeOffline.username}
                className="h-14 w-14 shrink-0 rounded-xl border border-white/25 object-cover"
              />
            ) : activeOffline ? (
              <VoxelSkinHead seed={activeOffline.uuid} size={56} />
            ) : (
              <img
                src="/src/assets/images/nexora_player_avatar_1798570325425.jpg"
                alt="No active player"
                referrerPolicy="no-referrer"
                className="h-14 w-14 shrink-0 rounded-xl border border-purple-400/45 object-cover"
              />
            )}

            <div className="min-w-0">
              <p className="text-[11px] font-medium text-purple-200">
                {activeMs
                  ? `Microsoft Account · ${activeMsBadge?.label ?? 'Re-auth Required'}`
                  : activeOffline
                    ? activeOffline.isDefault
                      ? 'Default Offline Account · Local Only'
                      : 'Active Offline Account · Local Only'
                    : 'No Account Selected'}
              </p>
              <p
                className="truncate font-display text-xl font-extrabold text-white"
                style={activeOffline?.nameColor ? { color: activeOffline.nameColor } : undefined}
              >
                {activeMs ? activeMs.username : activeOffline ? activeOffline.username : 'Select an Account'}
              </p>
              <p className="truncate font-mono text-xs text-slate-300/80">
                {activeMs
                  ? `UUID ${activeMs.uuid}`
                  : activeOffline
                    ? `UUID ${activeOffline.uuid}`
                    : 'Add or select a Microsoft or Offline account before launching'}
              </p>
            </div>
          </div>

          <div className="flex shrink-0 flex-wrap items-center gap-2">
            {activeMs && (
              <>
                <button
                  type="button"
                  onClick={() => handleRefreshMs(activeMs)}
                  disabled={refreshingId === activeMs.id}
                  className="nx-panel inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-3.5 text-xs font-semibold text-sky-200 hover:border-sky-300/50 disabled:opacity-50"
                >
                  <RefreshCw
                    className={`h-3.5 w-3.5 ${refreshingId === activeMs.id ? 'animate-spin' : ''}`}
                  />
                  {activeMs.sessionId ? 'Refresh Session' : 'Re-authenticate'}
                </button>
                <button
                  type="button"
                  onClick={() => onLogoutMicrosoft(activeMs.id)}
                  className="nx-panel inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-3.5 text-xs font-medium text-slate-200 hover:border-white/30"
                >
                  <LogOut className="h-3.5 w-3.5" />
                  Logout
                </button>
              </>
            )}
            {activeOffline && (
              <>
                <input
                  ref={skinRef}
                  type="file"
                  accept="image/png,image/jpeg,image/webp"
                  onChange={handleSkinUpload}
                  className="hidden"
                />
                <button
                  type="button"
                  onClick={() => skinRef.current?.click()}
                  className="nx-panel inline-flex min-h-[38px] items-center rounded-xl px-3.5 text-xs font-semibold text-purple-100 hover:border-purple-300/50"
                >
                  Upload Skin
                </button>
                <button
                  type="button"
                  onClick={() => onUpdateOffline(activeOffline.id, { isDefault: true })}
                  className="nx-panel inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-3.5 text-xs font-semibold text-amber-200 hover:border-amber-300/50"
                >
                  <Star className="h-3.5 w-3.5" />
                  {activeOffline.isDefault ? 'Default' : 'Set Default'}
                </button>
                <button
                  type="button"
                  onClick={() => onSelectAccount(null)}
                  className="nx-panel inline-flex min-h-[38px] items-center rounded-xl px-3.5 text-xs font-medium text-slate-200 hover:border-white/30"
                >
                  Deselect
                </button>
              </>
            )}
            <button
              type="button"
              onClick={onNavigateSettings}
              className="inline-flex min-h-[38px] items-center rounded-xl border border-purple-300/40 bg-purple-500/20 px-3.5 text-xs font-semibold text-purple-100 hover:bg-purple-500/30"
            >
              Settings
            </button>
          </div>
        </div>

        {/* Local Customization (Offline Profiles) */}
        {activeOffline && (
          <div className="grid grid-cols-1 gap-3 border-t border-white/12 pt-4 md:grid-cols-2">
            <div>
              <p className="text-[11px] font-semibold text-slate-200">Cape Style (Local Preview)</p>
              <div className="mt-2 flex flex-wrap gap-2">
                {CAPE_OPTIONS.map((cape) => (
                  <button
                    key={cape.id}
                    type="button"
                    onClick={() => onUpdateOffline(activeOffline.id, { capePreset: cape.id })}
                    className={`inline-flex items-center gap-2 rounded-xl border px-2.5 py-1.5 text-xs transition-colors ${
                      (activeOffline.capePreset ?? 'nexora_prism') === cape.id
                        ? 'border-white/45 bg-white/18 text-white'
                        : 'border-white/12 bg-white/[0.04] text-slate-300 hover:border-white/30'
                    }`}
                  >
                    <span className={`h-4 w-3 rounded-[3px] bg-gradient-to-b ${cape.gradient}`} />
                    {cape.label}
                  </button>
                ))}
              </div>
            </div>

            <div>
              <p className="text-[11px] font-semibold text-slate-200">Display Name Color</p>
              <div className="mt-2 flex flex-wrap gap-2">
                {NAME_COLOR_OPTIONS.map((swatch) => (
                  <button
                    key={swatch.value}
                    type="button"
                    onClick={() => onUpdateOffline(activeOffline.id, { nameColor: swatch.value })}
                    className={`inline-flex items-center gap-1.5 rounded-xl border px-2.5 py-1.5 text-xs transition-colors ${
                      (activeOffline.nameColor ?? '#FFFFFF') === swatch.value
                        ? 'border-white/45 bg-white/18 text-white'
                        : 'border-white/12 bg-white/[0.04] text-slate-300 hover:border-white/30'
                    }`}
                  >
                    <span className="h-3 w-3 rounded-full" style={{ backgroundColor: swatch.value }} />
                    {swatch.label}
                  </button>
                ))}
              </div>
            </div>
          </div>
        )}
      </section>

      {/* Collapsible Add Account Panel */}
      {addPanelOpen && (
        <section className="nx-panel rounded-2xl p-5">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/10 pb-3.5">
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setAddTab('microsoft')}
                className={`inline-flex min-h-[36px] items-center gap-1.5 rounded-xl px-3.5 text-xs font-semibold transition-colors ${
                  addTab === 'microsoft'
                    ? 'nx-nav-active text-white'
                    : 'border border-white/12 text-slate-300 hover:text-white'
                }`}
              >
                <KeyRound className="h-3.5 w-3.5" />
                Microsoft Account
              </button>
              <button
                type="button"
                onClick={() => setAddTab('offline')}
                className={`inline-flex min-h-[36px] items-center gap-1.5 rounded-xl px-3.5 text-xs font-semibold transition-colors ${
                  addTab === 'offline'
                    ? 'nx-nav-active text-white'
                    : 'border border-white/12 text-slate-300 hover:text-white'
                }`}
              >
                <UserPlus className="h-3.5 w-3.5" />
                Offline Account
              </button>
            </div>
            <button
              type="button"
              onClick={() => setAddPanelOpen(false)}
              aria-label="Close add account panel"
              className="rounded-lg p-1.5 text-slate-400 hover:bg-white/10 hover:text-white"
            >
              <X className="h-4 w-4" />
            </button>
          </div>

          <div className="mt-4">
            {addTab === 'microsoft' ? (
              <MicrosoftAuthPanel
                compact
                title="Add Official Microsoft Account"
                onAuthenticated={handleMsSuccess}
              />
            ) : (
              <form onSubmit={handleCreateOffline} className="space-y-3">
                <div className="flex flex-col gap-2.5 sm:flex-row">
                  <div className="flex flex-1 items-center gap-2.5">
                    {previewUuid ? <VoxelSkinHead seed={previewUuid} size={40} /> : null}
                    <input
                      type="text"
                      value={newUsername}
                      onChange={(e) => {
                        setNewUsername(e.target.value);
                        setFormError(null);
                      }}
                      maxLength={16}
                      placeholder="Minecraft username (3–16 chars: A–Z, 0–9, _)"
                      className="nx-input w-full rounded-xl px-3.5 py-2.5 font-mono text-sm placeholder:text-slate-500"
                    />
                  </div>
                  <button
                    type="submit"
                    className="nx-play-btn inline-flex min-h-[42px] shrink-0 items-center justify-center gap-2 whitespace-nowrap rounded-xl px-5 text-xs font-bold text-white"
                  >
                    <UserPlus className="h-4 w-4" />
                    Add Offline Account
                  </button>
                </div>

                {formError ? (
                  <p className="text-xs text-rose-400">{formError}</p>
                ) : previewError ? (
                  <p className="text-xs text-amber-300">{previewError}</p>
                ) : previewUuid ? (
                  <p className="truncate font-mono text-[11px] text-purple-300">
                    Local UUID v3: {previewUuid}
                  </p>
                ) : (
                  <p className="text-[11px] text-slate-400">
                    Offline profiles are local-only and do not verify Minecraft ownership or access
                    online-mode servers.
                  </p>
                )}
              </form>
            )}
          </div>
        </section>
      )}

      {/* Unified Account List */}
      <section className="nx-panel space-y-3 rounded-2xl p-5 sm:p-6">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="font-display text-sm font-bold text-white">Saved Accounts</h2>
            <p className="mt-0.5 text-xs text-slate-400">
              Switch between official Microsoft accounts and local offline profiles.
            </p>
          </div>
          <span className="font-mono text-[11px] nx-tabular text-purple-300">
            {totalAccounts} account{totalAccounts === 1 ? '' : 's'}
          </span>
        </div>

        {totalAccounts === 0 ? (
          <div className="rounded-xl border border-dashed border-white/15 px-4 py-8 text-center text-xs text-slate-300">
            No Minecraft accounts yet. Click <strong className="text-white">Add Account</strong> above
            to sign in with Microsoft or create a local offline profile.
          </div>
        ) : (
          <div className="space-y-2.5">
            {/* Microsoft Accounts */}
            {microsoftProfiles.map((profile) => {
              const isActive =
                activeAccountRef?.mode === 'microsoft' && activeAccountRef.id === profile.id;
              const badge = getMsStatusBadge(profile);
              const confirmKey = `ms:${profile.id}`;
              const isConfirming = confirmRemoveKey === confirmKey;

              return (
                <div
                  key={profile.id}
                  className={`space-y-3 rounded-xl border p-3.5 transition-colors ${
                    isActive
                      ? 'border-purple-400/70 bg-purple-500/12'
                      : 'border-white/[0.08] bg-[#0b0e1e]'
                  }`}
                >
                  <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                    <div className="flex min-w-0 items-center gap-3">
                      {profile.skinUrl ? (
                        <img
                          src={profile.skinUrl}
                          alt={profile.username}
                          referrerPolicy="no-referrer"
                          className="h-[42px] w-[42px] shrink-0 rounded-xl border border-emerald-400/35 object-cover"
                        />
                      ) : (
                        <VoxelSkinHead seed={profile.uuid} size={42} />
                      )}
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-x-2.5 gap-y-0.5">
                          <p className="truncate font-mono text-sm font-bold text-white">
                            {profile.username}
                          </p>
                          <span className="text-[11px] font-medium text-sky-300">
                            Microsoft Account
                          </span>
                          <span className={`text-[11px] font-medium ${badge.className}`}>
                            {badge.label}
                          </span>
                        </div>
                        <p className="truncate font-mono text-[11px] text-slate-400">
                          {profile.uuid}
                        </p>
                      </div>
                    </div>

                    <div className="flex shrink-0 flex-wrap items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() => onSelectAccount({ mode: 'microsoft', id: profile.id })}
                        className={`inline-flex min-h-[34px] items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1 text-xs font-semibold transition-colors ${
                          isActive
                            ? 'bg-[var(--nx-accent)] text-white'
                            : 'border border-purple-500/40 bg-purple-500/15 text-purple-200 hover:bg-purple-500/25'
                        }`}
                      >
                        <UserCheck className="h-3.5 w-3.5" />
                        {isActive ? 'Active' : 'Switch'}
                      </button>

                      <button
                        type="button"
                        onClick={() =>
                          reauthOpenForId === profile.id
                            ? setReauthOpenForId(null)
                            : handleRefreshMs(profile)
                        }
                        title={profile.sessionId ? 'Refresh session' : 'Re-authenticate'}
                        className="inline-flex min-h-[34px] items-center gap-1 rounded-lg border border-sky-400/35 bg-sky-500/12 px-2.5 text-xs font-medium text-sky-200 hover:bg-sky-500/20"
                      >
                        <RefreshCw
                          className={`h-3.5 w-3.5 ${refreshingId === profile.id ? 'animate-spin' : ''}`}
                        />
                        {profile.sessionId ? 'Refresh' : 'Re-auth'}
                      </button>

                      <button
                        type="button"
                        onClick={() => copyUuid(confirmKey, profile.uuid)}
                        aria-label={`Copy UUID for ${profile.username}`}
                        className="inline-flex h-[34px] w-[34px] items-center justify-center rounded-lg border border-white/10 text-slate-300 hover:border-purple-400/50 hover:text-white"
                      >
                        {copiedId === confirmKey ? (
                          <Check className="h-3.5 w-3.5 text-emerald-400" />
                        ) : (
                          <Copy className="h-3.5 w-3.5" />
                        )}
                      </button>

                      {profile.sessionId && (
                        <button
                          type="button"
                          onClick={() => onLogoutMicrosoft(profile.id)}
                          aria-label={`Log out ${profile.username}`}
                          title="Log out session"
                          className="inline-flex h-[34px] w-[34px] items-center justify-center rounded-lg border border-white/10 text-slate-300 hover:border-amber-300/50 hover:text-amber-200"
                        >
                          <LogOut className="h-3.5 w-3.5" />
                        </button>
                      )}

                      {isConfirming ? (
                        <div className="flex items-center gap-1">
                          <button
                            type="button"
                            onClick={() => {
                              onDeleteMicrosoft(profile.id);
                              setConfirmRemoveKey(null);
                            }}
                            className="inline-flex min-h-[34px] items-center rounded-lg bg-rose-600 px-2.5 text-xs font-semibold text-white hover:bg-rose-500"
                          >
                            Remove
                          </button>
                          <button
                            type="button"
                            onClick={() => setConfirmRemoveKey(null)}
                            className="inline-flex min-h-[34px] items-center rounded-lg border border-white/15 px-2 text-xs text-slate-300"
                          >
                            Cancel
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          onClick={() => setConfirmRemoveKey(confirmKey)}
                          aria-label={`Remove ${profile.username}`}
                          className="inline-flex h-[34px] w-[34px] items-center justify-center rounded-lg border border-white/10 text-rose-400 hover:border-rose-400/60 hover:bg-rose-500/10"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                  </div>

                  {reauthOpenForId === profile.id && (
                    <div className="border-t border-white/10 pt-3">
                      <MicrosoftAuthPanel
                        compact
                        title={`Re-authenticate ${profile.username}`}
                        onAuthenticated={handleMsSuccess}
                      />
                    </div>
                  )}
                </div>
              );
            })}

            {/* Offline Accounts */}
            {offlineProfiles.map((profile) => {
              const isActive =
                activeAccountRef?.mode === 'offline' && activeAccountRef.id === profile.id;
              const isEditing = editingId === profile.id;
              const confirmKey = `off:${profile.id}`;
              const isConfirming = confirmRemoveKey === confirmKey;

              return (
                <div
                  key={profile.id}
                  className={`rounded-xl border p-3.5 transition-colors ${
                    isActive
                      ? 'border-purple-400/70 bg-purple-500/12'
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
                        {profile.skinDataUrl ? (
                          <img
                            src={profile.skinDataUrl}
                            alt={profile.username}
                            className="h-[42px] w-[42px] shrink-0 rounded-xl border border-white/25 object-cover"
                          />
                        ) : (
                          <VoxelSkinHead seed={profile.uuid} size={42} />
                        )}
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-x-2.5 gap-y-0.5">
                            <p
                              className="truncate font-mono text-sm font-bold text-white"
                              style={profile.nameColor ? { color: profile.nameColor } : undefined}
                            >
                              {profile.username}
                            </p>
                            <span className="text-[11px] font-medium text-purple-300">
                              Offline Account
                            </span>
                            <span className="text-[11px] text-slate-400">Offline Only</span>
                          </div>
                          <p className="truncate font-mono text-[11px] text-slate-400">
                            {profile.uuid}
                          </p>
                        </div>
                      </div>

                      <div className="flex shrink-0 flex-wrap items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => onSelectAccount({ mode: 'offline', id: profile.id })}
                          className={`inline-flex min-h-[34px] items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1 text-xs font-semibold transition-colors ${
                            isActive
                              ? 'bg-[var(--nx-accent)] text-white'
                              : 'border border-purple-500/40 bg-purple-500/15 text-purple-200 hover:bg-purple-500/25'
                          }`}
                        >
                          <UserCheck className="h-3.5 w-3.5" />
                          {isActive ? 'Active' : 'Switch'}
                        </button>
                        <button
                          type="button"
                          onClick={() => copyUuid(confirmKey, profile.uuid)}
                          aria-label={`Copy UUID for ${profile.username}`}
                          className="inline-flex h-[34px] w-[34px] items-center justify-center rounded-lg border border-white/10 text-slate-300 hover:border-purple-400/50 hover:text-white"
                        >
                          {copiedId === confirmKey ? (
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

                        {isConfirming ? (
                          <div className="flex items-center gap-1">
                            <button
                              type="button"
                              onClick={() => {
                                onDeleteOffline(profile.id);
                                setConfirmRemoveKey(null);
                              }}
                              className="inline-flex min-h-[34px] items-center rounded-lg bg-rose-600 px-2.5 text-xs font-semibold text-white hover:bg-rose-500"
                            >
                              Remove
                            </button>
                            <button
                              type="button"
                              onClick={() => setConfirmRemoveKey(null)}
                              className="inline-flex min-h-[34px] items-center rounded-lg border border-white/15 px-2 text-xs text-slate-300"
                            >
                              Cancel
                            </button>
                          </div>
                        ) : (
                          <button
                            type="button"
                            onClick={() => setConfirmRemoveKey(confirmKey)}
                            aria-label={`Remove ${profile.username}`}
                            className="inline-flex h-[34px] w-[34px] items-center justify-center rounded-lg border border-white/10 text-rose-400 hover:border-rose-400/60 hover:bg-rose-500/10"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        )}
                      </div>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}

        <div className="flex items-start gap-2.5 border-t border-white/[0.07] pt-3.5 text-xs text-slate-400">
          <ShieldCheck className="mt-0.5 h-4 w-4 shrink-0 text-purple-400" />
          <span>
            Microsoft accounts verify game ownership via official Xbox Live &amp; Minecraft Services
            endpoints. Offline accounts stay strictly local and never bypass premium server checks.
          </span>
        </div>
      </section>
    </div>
  );
}
