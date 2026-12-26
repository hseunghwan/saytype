const PATHS = {
  home: 'M4 11.2 12 4.5l8 6.7V18a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z M9 15.5v-1M12 16.5v-3.5M15 15.5v-1',
  history: 'M4 12a8 8 0 1 0 2.6-5.9L4 8.5 M4 4.5v4h4 M12 8v4.3l2.8 1.7',
  dictionary: 'M6.5 4H18a1 1 0 0 1 1 1v15H6.5A1.5 1.5 0 0 1 5 18.5V5.5A1.5 1.5 0 0 1 6.5 4z M5 18.5A1.5 1.5 0 0 1 6.5 17H19 M9 13l3-6.5 3 6.5M10 11h4',
  server: 'M5 5h14a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z M5 13h14a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1z M7.5 8h.01M7.5 16h.01M11 8h5.5M11 16h5.5',
  settings: 'M4 7h8M18 7h2M4 17h2M12 17h8 M15 4.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z M9 14.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z',
  back: 'M19 12H5.5M11 6l-6 6 6 6',
  chevron: 'M9.5 6l6 6-6 6',
  close: 'M6.5 6.5l11 11M17.5 6.5l-11 11',
  check: 'M5 12.5l4.5 4.5L19 7.5',
  mic: 'M12 3.5a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3z M5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3',
  micOff: 'M9 9v2.5a3 3 0 0 0 4.8 2.4M15 11V6.5a3 3 0 0 0-5.7-1.3 M5.5 11.5a6.5 6.5 0 0 0 10.5 5.1M18.5 11.5a6.5 6.5 0 0 1-.4 2.2M12 18v3M4 4l16 16',
  bars: 'M4 10.5v3M8 7v10M12 4v16M16 7.5v9M20 10.5v3',
  edit: 'M4.5 19.5l1-4L16 5l3 3L8.5 18.5z M13.7 7.3l3 3 M13 19.5h6.5',
  translate: 'M3.5 6h9M8 4v2M10.5 6c-.7 3.5-3.2 6.3-6.5 7.5M5.5 6c.8 3 3 5.8 5.5 7 M12 20l4-9.5 4 9.5M13.4 17h5.2',
  compose: 'M4 6h9M4 11h6M4 16h5 M16.5 8.5l1.3 3.7 3.7 1.3-3.7 1.3-1.3 3.7-1.3-3.7-3.7-1.3 3.7-1.3z',
  search: 'M10.8 4.5a6.3 6.3 0 1 1 0 12.6 6.3 6.3 0 0 1 0-12.6z M15.5 15.5l4.3 4.3',
  add: 'M12 5v14M5 12h14',
  delete: 'M4.5 7h15M9.5 7V4.5h5V7M6.5 7l.8 11.6a1 1 0 0 0 1 .9h7.4a1 1 0 0 0 1-.9L17.5 7M10.3 11v4.5M13.7 11v4.5',
  copy: 'M9.5 8.5h9a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-9a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1z M5.5 15.5a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1h9a1 1 0 0 1 1 1',
  play: 'M8 5.3v13.4a.7.7 0 0 0 1.1.6l10-6.7a.7.7 0 0 0 0-1.2l-10-6.7A.7.7 0 0 0 8 5.3z',
  pause: 'M7 5h3.2v14H7zM13.8 5H17v14h-3.2z',
  retry: 'M19.5 12a7.5 7.5 0 1 1-2.3-5.4L19.5 9 M19.5 4.5V9H15',
  eye: 'M3 12c2-4 5.2-6 9-6s7 2 9 6c-2 4-5.2 6-9 6s-7-2-9-6z M12 9.3a2.7 2.7 0 1 1 0 5.4 2.7 2.7 0 0 1 0-5.4z',
  eyeOff: 'M9.5 6.4A9.7 9.7 0 0 1 12 6c3.8 0 7 2 9 6a13 13 0 0 1-2.4 3.3M6 8a12.5 12.5 0 0 0-3 4c2 4 5.2 6 9 6 1.7 0 3.2-.4 4.5-1.1M4 4l16 16M10 10.2a2.7 2.7 0 0 0 3.8 3.8',
  paste: 'M9 5.5H6.5a1 1 0 0 0-1 1v12a1 1 0 0 0 1 1h11a1 1 0 0 0 1-1v-12a1 1 0 0 0-1-1H15 M9 4h6v3.5H9z M9 12h6M9 15.5h4',
  info: 'M12 4a8 8 0 1 1 0 16 8 8 0 0 1 0-16z M12 11.5V16M12 8.2h.01',
  warning: 'M12 4.5l8.3 14.5H3.7z M12 10v4M12 16.5h.01',
  bubble: 'M5 4.5h14a1.5 1.5 0 0 1 1.5 1.5v8.5A1.5 1.5 0 0 1 19 16h-6l-4 4v-4H5a1.5 1.5 0 0 1-1.5-1.5V6A1.5 1.5 0 0 1 5 4.5z M9 9.2v2M12 8v4.5M15 9.2v2',
  keyboard: 'M4.5 6.5h15a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1z M7 10h.01M10.3 10h.01M13.7 10h.01M17 10h.01M8.5 14h7',
  phone: 'M8 3.5h8a1.5 1.5 0 0 1 1.5 1.5v14a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 19V5A1.5 1.5 0 0 1 8 3.5z M11 17.5h2',
  computer: 'M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z M9 19.5h6M12 16v3.5',
  cloud: 'M7.5 18.5a4 4 0 0 1-.6-7.9 5.3 5.3 0 0 1 10.3-.6 4.3 4.3 0 0 1-.4 8.5z',
  globe: 'M12 4a8 8 0 1 1 0 16 8 8 0 0 1 0-16z M4 12h16M12 4c2.3 2.2 3.5 5 3.5 8s-1.2 5.8-3.5 8c-2.3-2.2-3.5-5-3.5-8S9.7 6.2 12 4z',
  contrast: 'M12 4a8 8 0 1 1 0 16 8 8 0 0 1 0-16z M12 4v16M12 8l5.7-1.7M12 12h8M12 16l5.7 1.7',
  timer: 'M12 6.5a7 7 0 1 1 0 14 7 7 0 0 1 0-14z M12 10v3.7M10 3.5h4M18 6.5l1.3 1.3',
  polish: 'M5 19.5L14.5 10M12.7 8.2l3.1 3.1 M17 3.5v4M15 5.5h4M20 12v3M18.5 13.5h3M8 4.5v3M6.5 6h3',
  variants: 'M5 7h9a3 3 0 0 1 3 3v9M14.5 16.5L17 19l2.5-2.5M5 7v12',
  document: 'M6.5 3.5H14l4 4V19.5a1 1 0 0 1-1 1H6.5a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1z M8.5 11h7M8.5 14.5h7M8.5 7.5h3',
  select: 'M4.5 8V5.5a1 1 0 0 1 1-1H8M16 4.5h2.5a1 1 0 0 1 1 1V8M19.5 16v2.5a1 1 0 0 1-1 1H16M8 19.5H5.5a1 1 0 0 1-1-1V16 M8.5 12l2.5 2.5 4.5-5',
  undo: 'M8 5L4 9l4 4 M4 9h10a5 5 0 0 1 0 10H9',
  stop: 'M8 6.5h8A1.5 1.5 0 0 1 17.5 8v8a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 16V8A1.5 1.5 0 0 1 8 6.5z',
  folder: 'M4.5 6h5l2 2.5h8a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z',
  up: 'M12 19V5.5M6 11l6-6 6 6',
  power: 'M12 4v7.5 M7.2 7a7 7 0 1 0 9.6 0',
}

export type IconName = keyof typeof PATHS

const SOLID: ReadonlySet<IconName> = new Set<IconName>(['play', 'pause', 'stop'])

export function Icon({ name, size = 20 }: { name: IconName; size?: number }) {
  return (
    <svg className={SOLID.has(name) ? 'icon solid' : 'icon'} width={size} height={size} viewBox="0 0 24 24" aria-hidden="true">
      <path d={PATHS[name]} />
    </svg>
  )
}

/** The microphone of the app icon. */
export function VoiceMark({ size = 20 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round">
      <rect x="8.4" y="2.2" width="7.2" height="11.4" rx="3.6" fill="currentColor" stroke="none" />
      <path d="M5.2 11.1a6.8 6.5 0 0 0 13.6 0M12 17.6V21M8.4 21h7.2" />
    </svg>
  )
}
