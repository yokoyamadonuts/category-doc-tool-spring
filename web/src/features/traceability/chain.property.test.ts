import { describe, it, expect } from 'vitest'
import fc from 'fast-check'
import { nextCandidates } from './chain'
import type { FunctorSummary } from '../../api/queries'

const categoryIds = ['c0', 'c1', 'c2', 'c3']

// ID は重ならないようにする。カテゴリは少なくして、つながる関手が出やすくする
const functors = fc
  .array(fc.record({ source: fc.constantFrom(...categoryIds), target: fc.constantFrom(...categoryIds) }), { maxLength: 10 })
  .map((pairs): FunctorSummary[] =>
    pairs.map((p, i) => ({ id: `f${i}`, name: `関手 ${i}`, sourceCategory: p.source, targetCategory: p.target })),
  )

// 関手の一覧と、そのうちにあるとは限らない ID の鎖
const withChain = functors.chain((fs) =>
  fc.tuple(
    fc.constant(fs),
    fc.array(fc.oneof(fc.constantFrom(...fs.map((f) => f.id), 'f-none'), fc.constant('f-none')), { maxLength: 5 }),
  ),
)

describe('nextCandidates の性質', () => {
  it('鎖が空なら、すべての関手が候補', () => {
    fc.assert(
      fc.property(functors, (fs) => {
        expect(nextCandidates(fs, [])).toEqual(fs)
      }),
    )
  })

  it('候補はどれも、鎖の最後の関手の先から始まり、鎖にまだない関手', () => {
    fc.assert(
      fc.property(withChain, ([fs, chain]) => {
        fc.pre(chain.length > 0)
        const last = fs.find((f) => f.id === chain.at(-1))
        const ok = nextCandidates(fs, chain).every(
          (c) => last !== undefined && c.sourceCategory === last.targetCategory && !chain.includes(c.id),
        )
        expect(ok).toBe(true)
      }),
    )
  })

  it('その条件を満たす関手は、すべて候補に入る', () => {
    fc.assert(
      fc.property(withChain, ([fs, chain]) => {
        const last = fs.find((f) => f.id === chain.at(-1))
        fc.pre(chain.length > 0 && last !== undefined)
        const candidates = nextCandidates(fs, chain)
        const missing = fs.filter(
          (f) => f.sourceCategory === last!.targetCategory && !chain.includes(f.id) && !candidates.includes(f),
        )
        expect(missing).toEqual([])
      }),
    )
  })

  it('鎖の最後の ID が一覧になければ、候補はない', () => {
    fc.assert(
      fc.property(functors, fc.array(fc.constantFrom('f-none', 'f0'), { maxLength: 3 }), (fs, prefix) => {
        expect(nextCandidates(fs, [...prefix, 'f-none'])).toEqual([])
      }),
    )
  })
})
