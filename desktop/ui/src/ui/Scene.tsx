export type SceneName = 'dictate' | 'translate' | 'edit' | 'compose' | 'button' | 'microphone' | 'permission'

const Bar = ({ x, y, width, tone = 'ink' }: { x: number; y: number; width: number; tone?: string }) => (
  <rect className={tone} x={x} y={y} width={width} height="7" rx="3.5" />
)

function Wave({ x, y, height, tone = 'on-action' }: { x: number; y: number; height: number; tone?: string }) {
  return [0.45, 0.75, 1, 0.75, 0.45].map((share, i) => (
    <rect key={i} className={`${tone} beat`} style={{ animationDelay: `${i * -0.23}s` }} x={x + (i - 2) * 9 - 2} y={y - (height * share) / 2} width="4" height={height * share} rx="2" />
  ))
}

const Capsule = ({ y = 166, width = 96 }: { y?: number; width?: number }) => (
  <>
    <rect className="action" x={160 - width / 2} y={y - 18} width={width} height="36" rx="18" />
    <Wave x={160} y={y} height={20} />
  </>
)

const Window = ({ height = 116 }: { height?: number }) => (
  <>
    <rect className="card" x="40" y="18" width="240" height={height} rx="12" />
    {[56, 66, 76].map((x) => <circle key={x} className="faint" cx={x} cy="32" r="3" />)}
  </>
)

function Art({ name }: { name: SceneName }) {
  switch (name) {
    case 'dictate':
      return (
        <>
          <Window />
          <Bar x={58} y={54} width={196} tone="strong" />
          <Bar x={58} y={74} width={164} tone="strong" />
          <Bar x={58} y={94} width={84} tone="strong" />
          <rect className="strong" x="148" y="90" width="2" height="15" />
          <Capsule />
        </>
      )
    case 'compose':
      return (
        <>
          <Window />
          <Bar x={58} y={50} width={92} tone="mark" />
          <Bar x={58} y={70} width={198} />
          <Bar x={58} y={86} width={180} />
          <Bar x={58} y={102} width={118} />
          <Capsule />
        </>
      )
    case 'edit':
      return (
        <>
          <Window />
          <Bar x={58} y={54} width={180} />
          <rect className="selection" x="54" y="68" width="150" height="19" rx="5" />
          <Bar x={58} y={74} width={142} tone="strong" />
          <Bar x={58} y={98} width={120} />
          <Capsule />
        </>
      )
    case 'translate':
      return (
        <>
          <rect className="card" x="34" y="32" width="150" height="62" rx="14" />
          <Bar x={52} y={52} width={108} />
          <Bar x={52} y={68} width={74} />
          <path className="dash" d="M100 102v34h28" />
          <rect className="action" x="136" y="106" width="150" height="62" rx="14" />
          <Bar x={154} y={126} width={112} tone="on-action" />
          <Bar x={154} y={142} width={80} tone="on-action" />
        </>
      )
    case 'button':
      return (
        <>
          <Window />
          <rect className="faint" x="58" y="58" width="204" height="40" rx="10" />
          <Bar x={72} y={75} width={112} tone="strong" />
          <circle className="halo" cx="160" cy="166" r="24" />
          <circle className="action" cx="160" cy="166" r="18" />
          <Wave x={160} y={166} height={16} />
          <path className="pointer" d="M172 170l4.5 17 3.6-6.4 7.2-1.2z" />
        </>
      )
    case 'microphone':
      return (
        <>
          {[74, 62, 50].map((r) => <circle key={r} className="halo" cx="160" cy="100" r={r} />)}
          <rect className="action" x="102" y="74" width="116" height="52" rx="26" />
          <Wave x={160} y={100} height={30} />
        </>
      )
    case 'permission':
      return (
        <>
          <rect className="card" x="60" y="22" width="200" height="156" rx="14" />
          <Bar x={112} y={40} width={96} tone="strong" />
          <Bar x={82} y={68} width={92} />
          <rect className="accent" x="212" y="63" width="28" height="16" rx="8" />
          <circle className="on-accent" cx="232" cy="71" r="6" />
          <Bar x={82} y={98} width={74} />
          <rect className="accent" x="212" y="93" width="28" height="16" rx="8" />
          <circle className="on-accent" cx="232" cy="101" r="6" />
          <rect className="faint" x="82" y="134" width="74" height="26" rx="8" />
          <rect className="action" x="164" y="134" width="76" height="26" rx="8" />
          <Bar x={182} y={143} width={40} tone="on-action" />
        </>
      )
  }
}

export const Scene = ({ name }: { name: SceneName }) => (
  <div className="scene" aria-hidden="true">
    <svg viewBox="0 0 320 200"><Art name={name} /></svg>
  </div>
)
