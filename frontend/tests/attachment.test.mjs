import test from 'node:test'
import assert from 'node:assert/strict'
import { zipSync, strToU8 } from 'fflate'
import { attachmentName, previewKind, validateSignature, decodeText } from '../src/shared/components/attachment-preview/attachment.ts'
import { validateDocx } from '../src/shared/components/attachment-preview/officeGuard.ts'

test('format allowlist distinguishes original types and fails closed on unsafe/unsupported formats',()=>{
  assert.equal(previewKind('jdocindex/default/PDF'),'pdf')
  assert.equal(previewKind('md'),'markdown')
  assert.equal(previewKind('txt'),'text')
  assert.equal(previewKind('.docx'),'docx')
  assert.equal(previewKind('html'),'text')
  assert.equal(previewKind('xlsx'),'xlsx')
  assert.equal(previewKind('pptx'),'pptx')
  assert.equal(previewKind('PNG'),'image')
  for(const e of ['svg','docm','xls','ppt','exe','__proto__','']) assert.equal(previewKind(e),'unsupported')
  assert.equal(attachmentName({name:'a/b\\c',extension:'pdf',path:'/ignored'}),'a_b_c.pdf')
})
test('signatures reject mislabeled active content; Chinese original text decodes unchanged',async()=>{
  await validateSignature(new Blob(['%PDF-1.7']),'pdf','pdf')
  await validateSignature(new Blob([new Uint8Array([137,80,78,71,13,10,26,10])]),'image','png')
  await assert.rejects(validateSignature(new Blob(['<svg onload="alert(1)">']),'image','png'))
  await assert.rejects(validateSignature(new Blob(['<html>']),'pdf','pdf'))
  assert.equal(await decodeText(new Blob(['原件\n中文'])), '原件\n中文')
  assert.equal(await decodeText(new Blob([new Uint8Array([0xff,0xfe,0x2d,0x4e])])), '中')
})
const fixture = (extra={}, rel='<Relationships/>', doc='<w:document/>')=>new Blob([zipSync({
  '[Content_Types].xml':strToU8('<Types/>'),
  '_rels/.rels':strToU8(rel),
  'word/document.xml':strToU8(doc),
  ...extra,
})])
test('DOCX guard permits passive Office ZIP and rejects remote relationships, macros and embedded content',async()=>{
  await validateDocx(fixture())
  for(const blob of [
    fixture({}, '<Relationships><Relationship TargetMode="External" Target="https://example.invalid/a"/></Relationships>'),
    fixture({}, '<Relationships><Relationship Target="&#104;ttps://example.invalid/a"/></Relationships>'),
    fixture({'word/vbaProject.bin':strToU8('macro')}),
    fixture({'word/media/p.svg':strToU8('<svg/>')}),
    fixture({},'<Relationships/>','<w:altChunk />'),
    fixture({},'<Relationships/>','<!DOCTYPE w:document SYSTEM "https://example.invalid"><w:document/>'),
    fixture({},'<Relationships/>','<w:instrText>HYPERLINK</w:instrText>'),
  ]) await assert.rejects(validateDocx(blob))
})

import { parseDelimited, rtfText, readArchive } from '../src/shared/components/attachment-preview/structured.ts'
test('CSV/TSV structured preview keeps quoted commas, multiline cells and formula strings inert',()=>{
  const csv=parseDelimited('name,note\r\n"pig,1","line1\nline2"\r\n=HYPERLINK("x"),""',',')
  assert.deepEqual(csv.headers,['A','B'])
  assert.equal(csv.rows[1].A,'pig,1')
  assert.equal(csv.rows[1].B,'line1\nline2')
  assert.equal(csv.rows[2].A,'=HYPERLINK("x")')
  const tsv=parseDelimited('a\tb\n1\t2','\t')
  assert.equal(tsv.rows[1].B,'2')
  assert.throws(()=>parseDelimited('"unclosed',','))
})
test('RTF original text extraction preserves Chinese Unicode and ignores embedded destinations',()=>{
  assert.equal(rtfText(String.raw`{\rtf1\ansi\uc1 {\fonttbl{\f0 Arial;}}\f0 \u20013?\u25991?\par text}`),'中文\ntext')
  assert.equal(rtfText(String.raw`{\rtf1\ansi\ansicpg936 \'d6\'d0}`),'中')
  assert.equal(rtfText(String.raw`{\rtf1 visible{\*\objdata malicious} tail}`),'visible tail')
})
test('bounded structured archive rejects active embedded binaries and traversal',async()=>{
  const archive=await readArchive(new Blob([zipSync({'word/document.xml':strToU8('<w:document/>')})]))
  assert.ok(archive['word/document.xml'])
  await assert.rejects(readArchive(new Blob([zipSync({'../evil.xml':strToU8('x')})])))
  await assert.rejects(readArchive(new Blob([zipSync({'word/vbaProject.bin':strToU8('x')})])))
})
