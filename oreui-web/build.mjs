import { build } from 'esbuild'
import { copyFileSync, mkdirSync } from 'node:fs'

const out = '../src/main/resources/assets/vlown/oreui'
mkdirSync(out, { recursive: true })

await build({
  entryPoints: ['src/main.jsx'],
  bundle: true,
  minify: true,
  format: 'iife',
  target: 'chrome120',
  jsx: 'transform',
  loader: { '.js': 'jsx' },
  define: { 'process.env.NODE_ENV': '"production"' },
  outfile: `${out}/app.js`,
})
copyFileSync('src/index.html', `${out}/index.html`)
copyFileSync('src/app.css', `${out}/app.css`)
