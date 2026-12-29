export function GrassBlockIcon({ variant = 'grass' }: { variant?: 'grass' | 'oak' | 'moss' | 'dirt' }) {
  const topMain =
    variant === 'grass'
      ? '#5CB85C'
      : variant === 'oak'
        ? '#4FA84D'
        : variant === 'moss'
          ? '#65A30D'
          : '#A16207';
  const topLight =
    variant === 'grass'
      ? '#7ED957'
      : variant === 'oak'
        ? '#6BD65B'
        : variant === 'moss'
          ? '#84CC16'
          : '#B45309';
  const sideLeft = variant === 'dirt' ? '#784A24' : '#6B4226';
  const sideRight = variant === 'dirt' ? '#5C371B' : '#4E2F1A';
  const lipColor =
    variant === 'grass'
      ? '#4E9F3D'
      : variant === 'oak'
        ? '#3E8E3A'
        : variant === 'moss'
          ? '#4D7C0F'
          : '#92400E';

  return (
    <svg viewBox="0 0 64 64" className="h-11 w-11 shrink-0 drop-shadow-[0_6px_12px_rgba(0,0,0,0.45)]" aria-hidden="true">
      {/* Top isometric face */}
      <polygon points="32,8 56,21 32,34 8,21" fill={topMain} />
      <polygon points="32,11 48,19.5 32,28 16,19.5" fill={topLight} opacity="0.45" />
      <rect x="26" y="16" width="5" height="3" fill={topLight} opacity="0.55" transform="rotate(-26 26 16)" />
      {/* Left face */}
      <polygon points="8,21 32,34 32,56 8,43" fill={sideLeft} />
      {/* Right face */}
      <polygon points="56,21 32,34 32,56 56,43" fill={sideRight} />
      {/* Grass lip overhang */}
      {variant !== 'dirt' && (
        <>
          <polygon points="8,21 32,34 32,40 27,37 23,39 18,34 13,34 8,29" fill={lipColor} />
          <polygon points="56,21 32,34 32,40 37,37 42,38 47,33 52,32 56,28" fill="#3C7D32" />
        </>
      )}
      {/* Subtle voxel pixels */}
      <rect x="14" y="39" width="4" height="4" fill="#4B2B15" opacity="0.55" />
      <rect x="22" y="45" width="4" height="4" fill="#8A5833" opacity="0.45" />
      <rect x="40" y="41" width="4" height="4" fill="#3A2212" opacity="0.6" />
      <rect x="48" y="35" width="3" height="3" fill="#704528" opacity="0.4" />
    </svg>
  );
}

export function FabricLoaderIcon() {
  return (
    <svg viewBox="0 0 64 64" className="h-11 w-11 shrink-0 drop-shadow-[0_6px_14px_rgba(0,0,0,0.45)]" aria-hidden="true">
      <g transform="rotate(-32 32 32)">
        <rect x="14" y="16" width="36" height="32" rx="4" fill="#E5DEC9" />
        <rect x="14" y="16" width="36" height="7" rx="3" fill="#C9BEA0" />
        <rect x="14" y="41" width="36" height="7" rx="3" fill="#A99D7D" />
        <path d="M19 28h26M19 34h20" stroke="#9C8F70" strokeWidth="2.5" strokeLinecap="round" />
        <circle cx="17" cy="19.5" r="2.2" fill="#8C7E5F" />
        <circle cx="47" cy="44.5" r="2.2" fill="#786C4F" />
      </g>
    </svg>
  );
}

export function ForgeLoaderIcon() {
  return (
    <svg viewBox="0 0 64 64" className="h-11 w-11 shrink-0 drop-shadow-[0_6px_14px_rgba(0,0,0,0.45)]" aria-hidden="true">
      <polygon points="10,20 54,20 50,30 14,30" fill="#94A3B8" />
      <polygon points="10,20 54,20 52,24 12,24" fill="#CBD5E1" />
      <rect x="24" y="30" width="16" height="10" fill="#475569" />
      <polygon points="16,40 48,40 52,48 12,48" fill="#64748B" />
      <rect x="12" y="46" width="40" height="4" rx="1" fill="#334155" />
    </svg>
  );
}

export function QuiltLoaderIcon() {
  return (
    <svg viewBox="0 0 64 64" className="h-11 w-11 shrink-0 drop-shadow-[0_6px_14px_rgba(99,102,241,0.35)]" aria-hidden="true">
      <g transform="rotate(45 32 32)">
        <rect x="14" y="14" width="18" height="18" rx="2" fill="#60A5FA" />
        <rect x="32" y="14" width="18" height="18" rx="2" fill="#818CF8" />
        <rect x="14" y="32" width="18" height="18" rx="2" fill="#3B82F6" />
        <rect x="32" y="32" width="18" height="18" rx="2" fill="#A855F7" />
        <rect x="25" y="25" width="14" height="14" rx="2" fill="#C4B5FD" opacity="0.55" />
      </g>
    </svg>
  );
}

export function CreeperAccentArt() {
  return (
    <svg viewBox="0 0 120 120" className="h-28 w-28 opacity-40" aria-hidden="true">
      <rect x="14" y="8" width="92" height="92" rx="6" fill="#C084FC" />
      <rect x="28" y="30" width="22" height="22" fill="#2E1065" />
      <rect x="70" y="30" width="22" height="22" fill="#2E1065" />
      <rect x="49" y="52" width="22" height="24" fill="#2E1065" />
      <rect x="37" y="62" width="16" height="28" fill="#2E1065" />
      <rect x="67" y="62" width="16" height="28" fill="#2E1065" />
    </svg>
  );
}
