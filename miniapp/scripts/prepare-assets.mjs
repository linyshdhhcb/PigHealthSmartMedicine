import sharp from 'sharp'
import { mkdir } from 'node:fs/promises'
const dir = 'src/static/muzhi'
await mkdir(dir, { recursive: true })
for (const name of [
  'dashboard',
  'assignment',
  'assistant',
  'profile',
  'inspection',
  'incident',
  'case',
  'inbox',
  'triage',
  'disease',
  'medicine',
  'followup',
  'herd',
]) {
  await sharp('../frontend/public/icons/' + name + '.svg', { density: 192 })
    .resize(96, 96)
    .png()
    .toFile(dir + '/' + name + '.png')
}
for (const name of ['farm', 'inspection', 'knowledge']) {
  await sharp('../frontend/public/brand/' + name + '.png')
    .resize({ width: 840, withoutEnlargement: true })
    .jpeg({ quality: 82 })
    .toFile(dir + '/' + name + '.jpg')
}
await sharp('../frontend/public/brand/pig.jpg')
  .resize({ width: 144 })
  .jpeg()
  .toFile(dir + '/pig.jpg')
