import { describe, it, expect } from 'vitest'
import fc from 'fast-check'
import { summarize } from './summary'
import type { Schemas } from '../../api/queries'

const messages = fc.array(fc.string({ minLength: 1 }), { maxLength: 4 })
const entry = fc.record({
  id: fc.string({ minLength: 1 }),
  name: fc.string(),
  valid: fc.boolean(),
  errors: messages,
  warnings: messages,
})
const entries = fc.array(entry, { maxLength: 5 })
const report = (valid: boolean) =>
  fc.record({ valid: fc.constant(valid), categories: entries, functors: entries, naturalTransformations: entries })

const total = (r: Schemas['VerificationReport'], key: 'errors' | 'warnings') =>
  [...r.categories, ...r.functors, ...r.naturalTransformations].reduce((sum, e) => sum + e[key].length, 0)

describe('summarize の性質', () => {
  it('誤りの件数は、すべての項目の誤りの長さの和', () => {
    fc.assert(
      fc.property(report(false), (r) => {
        expect(summarize(r).text.startsWith(`誤りが ${total(r, 'errors')} 件あります`)).toBe(true)
      }),
    )
  })

  it('警告の件数は、すべての項目の警告の長さの和で、あるときだけ文言に入る', () => {
    fc.assert(
      fc.property(fc.boolean().chain(report), (r) => {
        const { text } = summarize(r)
        const warnings = total(r, 'warnings')
        expect(text.endsWith(`。警告が ${warnings} 件あります`)).toBe(warnings > 0)
        expect(text.includes('警告')).toBe(warnings > 0)
      }),
    )
  })

  it('valid の報告は、誤りの件数にかかわらず「すべての検証を通りました」で始まる', () => {
    fc.assert(
      fc.property(report(true), (r) => {
        expect(summarize(r).text.startsWith('すべての検証を通りました')).toBe(true)
        expect(summarize(r).text).not.toContain('誤りが')
      }),
    )
  })
})
