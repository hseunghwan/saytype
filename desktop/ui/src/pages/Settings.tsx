import { useState } from 'react'
import type { Settings as Stored } from '../api'
import { useApp } from '../app/store'
import { durationText } from '../lib/format'
import { languageName } from '../lib/languages'
import { Row, RowButton, Section, Segmented, Select, SwitchRow } from '../ui/controls'
import { RecognitionDialog, TargetsEditor, VariantsDialog } from './Languages'
import { MicSelect, MicTest } from './MicCheck'
import { ShortcutEditor } from './ShortcutEditor'

const LIMITS = [60, 180, 300, 600, 900, 1200, 1800]

export function Settings() {
  const { t, lang, settings, platform, update } = useApp()
  const [dialog, setDialog] = useState<'recognition' | 'variants' | null>(null)
  const set = (change: Partial<Stored>) => void update((s) => ({ ...s, ...change }))
  const { recordingLimitSeconds: limit, recognitionLanguage } = settings
  const limits = LIMITS.includes(limit) ? LIMITS : [...LIMITS, limit].toSorted((a, b) => a - b)

  return (
    <div className="page">
      <header className="page-head"><h1>{t.nav.settings}</h1></header>
      <Section title={t.shortcuts.title}>
        <p className="lead">{t.use.how(platform.canHold, platform.escCancels)}</p>
        <ShortcutEditor />
      </Section>
      <Section title={t.settings.voice}>
        <div className="rows">
          <Row icon="mic" id="microphone" title={t.settings.microphone}><MicSelect labelledBy="microphone" /></Row>
          <div className="row under"><MicTest /></div>
          <RowButton
            icon="bars"
            title={t.settings.recognition}
            value={recognitionLanguage ? languageName(recognitionLanguage, lang) : t.settings.recognitionAuto}
            onClick={() => setDialog('recognition')}
          />
          <SwitchRow icon="polish" title={t.settings.polish} note={t.settings.polishBody} checked={settings.polishEnabled} onChange={(polishEnabled) => set({ polishEnabled })} />
          <Row icon="timer" id="limit" title={t.settings.limit}>
            <Select aria-labelledby="limit" value={limit} onChange={(e) => set({ recordingLimitSeconds: Number(e.target.value) })}>
              {limits.map((seconds) => <option key={seconds} value={seconds}>{durationText(seconds * 1000, t)}</option>)}
            </Select>
          </Row>
        </div>
      </Section>
      <Section title={t.settings.languages}>
        <div className="rows">
          <Row icon="translate" title={t.settings.targets} note={t.settings.targetsBody} />
          <div className="row under"><TargetsEditor /></div>
          <RowButton icon="variants" title={t.settings.variants} note={t.settings.variantsRow} onClick={() => setDialog('variants')} />
        </div>
      </Section>
      <Section title={t.settings.app}>
        <div className="rows">
          <SwitchRow icon="bubble" title={t.settings.floating} note={t.settings.floatingBody} checked={settings.floatingButton} onChange={(floatingButton) => set({ floatingButton })} />
          <SwitchRow icon="power" title={t.settings.launch} note={t.settings.launchBody} checked={settings.launchAtLogin} onChange={(launchAtLogin) => set({ launchAtLogin })} />
          <Row icon="globe" id="ui-language" title={t.settings.interface}>
            <Select aria-labelledby="ui-language" value={settings.uiLanguage ?? ''} onChange={(e) => set({ uiLanguage: e.target.value === 'ko' || e.target.value === 'en' ? e.target.value : null })}>
              <option value="">{t.settings.followSystem}</option>
              <option value="en">English</option>
              <option value="ko">한국어</option>
            </Select>
          </Row>
          <Row icon="contrast" title={t.settings.appearance}>
            <Segmented
              label={t.settings.appearance}
              value={settings.appearance}
              onChange={(appearance) => set({ appearance })}
              options={[
                { value: 'system', label: t.settings.followSystem },
                { value: 'light', label: t.settings.light },
                { value: 'dark', label: t.settings.dark },
              ]}
            />
          </Row>
        </div>
      </Section>
      <Section title={t.settings.about}>
        <p className="lead">{t.settings.aboutBody}</p>
        <div className="rows">
          <Row icon="info" title={t.settings.version}><span className="row-value">{platform.version}</span></Row>
        </div>
      </Section>
      <Section title={t.settings.licenses}>
        <ul className="rows licenses">
          <li className="row"><span className="row-text row-title">SayType</span><span className="note">MIT</span></li>
          <li className="row"><span className="row-text row-title">OpenTypeless</span><span className="note">{t.settings.licensePrompts}</span></li>
          <li className="row"><span className="row-text row-title">Tauri</span><span className="note">MIT, Apache-2.0</span></li>
          <li className="row"><span className="row-text row-title">React</span><span className="note">MIT</span></li>
        </ul>
        <p className="note">{t.settings.licensesBody}</p>
      </Section>
      {dialog === 'recognition' && <RecognitionDialog onClose={() => setDialog(null)} />}
      {dialog === 'variants' && <VariantsDialog onClose={() => setDialog(null)} />}
    </div>
  )
}
