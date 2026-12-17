// Experimental Ore UI front end for Vlown. Built on react-facet (the Mojang/ore-ui state + renderer packages).
import React, { useCallback, useEffect, useRef } from 'react'
import { createRoot } from '@react-facet/dom-fiber'
import { useFacetState, useFacetMap, useFacetUnwrap, NO_VALUE } from '@react-facet/core'

const post = (path, body) =>
  fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body ?? {}) }).catch(() => {})

const Toggle = ({ control }) => {
  const [on, setOn] = useFacetState(control.value)
  const mark = useFacetMap((v) => (v ? '\u2713' : ''), [], [on])
  const current = useRef(control.value)
  const flip = useCallback(() => {
    current.current = !current.current
    setOn(current.current)
    post('api/set', { key: control.key, value: current.current })
  }, [control])
  return (
    <div className="row" onClick={flip}>
      <span className="label">{control.label}</span>
      <fast-div className={useFacetMap((v) => (v ? 'check on' : 'check'), [], [on])}>
        <fast-text text={mark} />
      </fast-div>
    </div>
  )
}

const Slider = ({ control }) => {
  const [value, setValue] = useFacetState(control.value)
  const text = useFacetMap((v) => String(v), [], [value])
  const set = useCallback((next) => {
    setValue(next)
    post('api/set', { key: control.key, value: next })
  }, [control])
  const chips = control.max - control.min <= 7
  return (
    <div className="row">
      <span className="label">{control.label}</span>
      {chips ? (
        <ChipRow control={control} value={value} set={set} />
      ) : (
        <>
          <input className="slider" type="range" min={control.min} max={control.max} step="1" defaultValue={control.value}
            onInput={(e) => set(parseInt(e.target.value, 10))} />
          <span className="value"><fast-text text={text} /></span>
        </>
      )}
    </div>
  )
}

const ChipRow = ({ control, value, set }) => {
  const current = useFacetUnwrap(value)
  const items = []
  for (let i = control.min; i <= control.max; i++) items.push(i)
  return (
    <div className="chips">
      {items.map((i) => (
        <button key={i} className={i === current ? 'chip on' : 'chip'} onClick={() => set(i)}>{i}</button>
      ))}
    </div>
  )
}

const App = ({ modules }) => {
  const [selected, setSelected] = useFacetState(0)
  const index = useFacetUnwrap(selected)
  const module = modules[index === NO_VALUE || index === undefined ? 0 : index]
  useEffect(() => {
    const onKey = (e) => { if (e.key === 'Escape') post('api/close') }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [])
  return (
    <div className="panel">
      <div className="header">
        <span><span className="title">Vlown Visuals</span><span className="badge">Ore UI engine · experimental</span></span>
        <button className="close" onClick={() => post('api/close')}>{'\u2715'}</button>
      </div>
      <div className="body">
        <div className="tabs">
          {modules.map((m, i) => (
            <button key={m.name} className={i === index ? 'tab sel' : 'tab'} onClick={() => setSelected(i)}>{m.name}</button>
          ))}
        </div>
        <div className="page" key={module.name}>
          <h2>{module.name}</h2>
          {module.controls.map((c) => (c.type === 'toggle' ? <Toggle key={c.key} control={c} /> : <Slider key={c.key} control={c} />))}
          {module.note ? <div className="note">{module.note}</div> : null}
        </div>
      </div>
    </div>
  )
}

fetch('api/state')
  .then((r) => r.json())
  .then((state) => createRoot(document.getElementById('root')).render(<App modules={state.modules} />))
  .catch((e) => { document.getElementById('root').textContent = 'Vlown: could not load state (' + e + ')' })
