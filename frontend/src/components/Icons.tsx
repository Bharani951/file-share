// Small line icons drawn with SVG. stroke="currentColor" = they take the text colour around them.
// aria-hidden: they are decoration; the button or text next to them carries the meaning.

type IconProps = { size?: number };

function Svg({
  size = 18,
  strokeWidth = 2,
  children,
}: IconProps & { strokeWidth?: number; children: React.ReactNode }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={strokeWidth}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {children}
    </svg>
  );
}

export function UploadIcon({ size }: IconProps) {
  return (
    <Svg size={size}>
      <path d="M12 15V4" />
      <path d="M7 9l5-5 5 5" />
      <path d="M4 15v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3" />
    </Svg>
  );
}

export function DownloadIcon({ size }: IconProps) {
  return (
    <Svg size={size} strokeWidth={2.2}>
      <path d="M12 4v11" />
      <path d="M7 10l5 5 5-5" />
      <path d="M5 20h14" />
    </Svg>
  );
}

export function CopyIcon({ size }: IconProps) {
  return (
    <Svg size={size}>
      <rect x="9" y="9" width="11" height="11" rx="2" />
      <path d="M5 15V6a2 2 0 0 1 2-2h8" />
    </Svg>
  );
}

export function TrashIcon({ size }: IconProps) {
  return (
    <Svg size={size}>
      <path d="M4 7h16" />
      <path d="M10 11v6M14 11v6" />
      <path d="M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12" />
      <path d="M9 7V4h6v3" />
    </Svg>
  );
}

export function XIcon({ size }: IconProps) {
  return (
    <Svg size={size}>
      <path d="M6 6l12 12M18 6L6 18" />
    </Svg>
  );
}

export function CheckIcon({ size }: IconProps) {
  return (
    <Svg size={size} strokeWidth={2.6}>
      <path d="M5 12.5l4.5 4.5L19 7.5" />
    </Svg>
  );
}

export function AlertIcon({ size = 20 }: IconProps) {
  return (
    <Svg size={size}>
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7.5v5.5" />
      <path d="M12 16.5v.5" />
    </Svg>
  );
}

export function KeyIcon({ size = 22 }: IconProps) {
  return (
    <Svg size={size}>
      <circle cx="8" cy="15" r="4" />
      <path d="M10.8 12.2L20 3" />
      <path d="M16 7l3 3" />
    </Svg>
  );
}

export function FileIcon({ size = 16 }: IconProps) {
  return (
    <Svg size={size}>
      <path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z" />
      <path d="M14 3v5h5" />
    </Svg>
  );
}

export function HourglassIcon({ size = 26 }: IconProps) {
  return (
    <Svg size={size}>
      <path d="M7 3h10" />
      <path d="M7 21h10" />
      <path d="M8 3c0 5 8 6 8 9s-8 4-8 9" />
      <path d="M16 3c0 5-8 6-8 9s8 4 8 9" />
    </Svg>
  );
}

export function SearchIcon({ size = 26 }: IconProps) {
  return (
    <Svg size={size}>
      <circle cx="11" cy="11" r="6.5" />
      <path d="M16 16l4.5 4.5" />
    </Svg>
  );
}

/** The logo: an orange tile with an hourglass, because every link runs out. */
export function Logo({ size = 30 }: IconProps) {
  return (
    <svg width={size} height={size} viewBox="0 0 32 32" aria-hidden="true">
      <rect x="1" y="1" width="30" height="30" rx="8" fill="#FF6A2B" />
      <path
        d="M10.5 8h11M10.5 24h11M12 8l8 16M20 8l-8 16"
        fill="none"
        stroke="#11161D"
        strokeWidth="2.2"
        strokeLinecap="round"
      />
      <path d="M13.6 21.5h4.8L16 17.8z" fill="#11161D" />
    </svg>
  );
}
