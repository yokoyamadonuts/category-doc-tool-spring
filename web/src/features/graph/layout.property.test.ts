import { describe, it, expect } from 'vitest'
import fc from 'fast-check'
import ELK from 'elkjs/lib/elk.bundled.js'
import { layoutGraph as layoutWith, NODE_WIDTH, NODE_HEIGHT } from './layout'
import type { CategoryGraph } from '../../api/queries'

// Worker のない環境なので、同期版の ELK を渡す
const elk = new ELK()
const layoutGraph = (graph: CategoryGraph) => layoutWith(graph, elk)

// ELK は遅いので、小さなグラフを少ない回数で試す。
// 恒等射のフラグは両端と無関係に付く(自己ループでも恒等射でない射は矢印)。
// 両端は、存在しない文書 'ghost' も選ぶ(描かれない)。
const graphs = fc.integer({ min: 0, max: 8 }).chain((n) => {
  const ids = [...Array.from({ length: n }, (_, i) => `o${i}`), 'ghost']
  return fc
    .tuple(
      fc.array(fc.record({ title: fc.string(), domain: fc.string() }), { minLength: n, maxLength: n }),
      fc.array(
        fc.record({
          name: fc.string({ maxLength: 12 }),
          source: fc.constantFrom(...ids),
          target: fc.constantFrom(...ids),
          identity: fc.boolean(),
        }),
        { maxLength: 12 },
      ),
    )
    .map(
      ([objects, morphisms]): CategoryGraph => ({
        id: 'g',
        name: 'G',
        objects: objects.map((o, i) => ({ id: `o${i}`, ...o })),
        morphisms: morphisms.map((m, i) => ({ id: `m${i}`, ...m })),
      }),
    )
})

const options = { numRuns: 50 }

describe('layoutGraph の性質', () => {
  it('文書ごとに節点が1つ、順序も保つ', async () => {
    await fc.assert(
      fc.asyncProperty(graphs, async (graph) => {
        const { nodes } = await layoutGraph(graph)
        expect(nodes.map((n) => n.id)).toEqual(graph.objects.map((o) => o.id))
      }),
      options,
    )
  })

  it('恒等射でなく両端がグラフにある射ごとに、矢印が1つ', async () => {
    await fc.assert(
      fc.asyncProperty(graphs, async (graph) => {
        const ids = new Set(graph.objects.map((o) => o.id))
        const expected = graph.morphisms.filter((m) => !m.identity && ids.has(m.source) && ids.has(m.target))
        const { edges } = await layoutGraph(graph)
        expect(edges.map((e) => [e.id, e.source, e.target])).toEqual(expected.map((m) => [m.id, m.source, m.target]))
      }),
      options,
    )
  })

  it('描かなかった恒等射の数は、恒等射の数', async () => {
    await fc.assert(
      fc.asyncProperty(graphs, async (graph) => {
        const { omittedIdentities } = await layoutGraph(graph)
        expect(omittedIdentities).toBe(graph.morphisms.filter((m) => m.identity).length)
      }),
      options,
    )
  })

  it('節点どうしは重ならない', async () => {
    await fc.assert(
      fc.asyncProperty(graphs, async (graph) => {
        const { nodes } = await layoutGraph(graph)
        for (const [i, a] of nodes.entries()) {
          for (const b of nodes.slice(i + 1)) {
            const apart =
              Math.abs(a.position.x - b.position.x) >= NODE_WIDTH || Math.abs(a.position.y - b.position.y) >= NODE_HEIGHT
            expect(apart, `${a.id} と ${b.id}`).toBe(true)
          }
        }
      }),
      options,
    )
  })
})
