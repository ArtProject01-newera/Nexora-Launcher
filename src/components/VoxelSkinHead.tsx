/** Deterministic 8x8 voxel player head avatar seeded from Minecraft UUID */
export function VoxelSkinHead({ seed, size = 44 }: { seed: string; size?: number }) {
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
      className="shrink-0 rounded-xl border border-purple-400/35 bg-[#12162b]"
      aria-hidden="true"
    >
      <rect width="8" height="8" fill={skinBase} />
      <rect x="0" y="0" width="8" height="2" fill={hairColor} />
      <rect x="0" y="2" width="1" height="2" fill={hairDark} />
      <rect x="7" y="2" width="1" height="2" fill={hairDark} />
      <rect x="1" y="1" width="2" height="1" fill={hairDark} />
      <rect x="5" y="1" width="2" height="1" fill={hairDark} />
      <rect x="1" y="4" width="1" height="1" fill="#f8fafc" />
      <rect x="2" y="4" width="1" height="1" fill={eyeColor} />
      <rect x="5" y="4" width="1" height="1" fill={eyeColor} />
      <rect x="6" y="4" width="1" height="1" fill="#f8fafc" />
      <rect x="3" y="5" width="2" height="1" fill={skinShade} />
      <rect x="3" y="6" width="2" height="1" fill="#8b5a3c" />
    </svg>
  );
}
