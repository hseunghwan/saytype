import { useState } from 'react'
import { useApp } from '../app/store'
import { Segmented } from '../ui/controls'
import { LocalGateway } from './LocalGateway'
import { RemoteForm } from './RemoteForm'

export type Place = 'here' | 'there'

/** Which way of reaching a gateway is on screen. It starts with the one in use. */
export function usePlace() {
  const { settings, platform } = useApp()
  const inUse = settings.server.localFolder !== null || !settings.server.baseUrl ? 'here' : 'there'
  return useState<Place>(platform.canRunServer ? inUse : 'there')
}

export function PlacePicker({ place, onChange }: { place: Place; onChange: (place: Place) => void }) {
  const { t } = useApp()
  return (
    <Segmented
      label={t.server.where}
      value={place}
      onChange={onChange}
      options={[
        { value: 'here', label: t.server.here },
        { value: 'there', label: t.server.there },
      ]}
    />
  )
}

export function Server() {
  const { t, platform } = useApp()
  const [place, setPlace] = usePlace()
  return (
    <div className="page">
      <header className="page-head"><h1>{t.nav.server}</h1></header>
      <p className="lead">{t.server.intro}</p>
      {platform.canRunServer && <PlacePicker place={place} onChange={setPlace} />}
      {place === 'here' ? <LocalGateway /> : <RemoteForm />}
    </div>
  )
}
