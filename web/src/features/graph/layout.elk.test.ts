import { describe, it, expect } from 'vitest'
import type { ELK, ElkNode } from 'elkjs/lib/elk-api.js'
import { layoutGraph, NODE_WIDTH, NODE_HEIGHT } from './layout'
import type { CategoryGraph } from '../../api/queries'

// ELK 本体ではなく、渡した入力を記録して決めた結果を返す偽物。
// layoutGraph が ELK へ何を渡し、返ってきた値をどう画面の形にするかを、1つずつ確かめる。
function fakeElk(result: ElkNode) {
  const calls: ElkNode[] = []
  const elk = {
    layout: async (input: ElkNode) => {
      calls.push(input)
      return result
    },
  } as unknown as ELK
  return { elk, calls }
}

const graph: CategoryGraph = {
  id: 'g1',
  name: 'G',
  objects: [
    { id: 'a', title: 'A文書', domain: 'infra' },
    { id: 'b', title: 'B文書', domain: 'app' },
  ],
  morphisms: [
    { id: 'm1', name: 'depends', source: 'a', target: 'b', identity: false },
    { id: 'id-a', name: 'id', source: 'a', target: 'a', identity: true },
    { id: 'bad', name: 'ghost', source: 'a', target: 'zzz', identity: false },
  ],
}

describe('layoutGraph が ELK に渡す入力', () => {
  it('配置の設定、節点の大きさ、矢印と名前の場所を渡す', async () => {
    const { elk, calls } = fakeElk({ id: 'g1' })

    await layoutGraph(graph, elk)

    expect(calls).toHaveLength(1)
    expect(calls[0]).toEqual({
      id: 'g1',
      layoutOptions: {
        'elk.algorithm': 'layered',
        'elk.direction': 'RIGHT',
        'elk.spacing.nodeNode': '40',
        'elk.layered.spacing.nodeNodeBetweenLayers': '80',
        'elk.edgeRouting': 'ORTHOGONAL',
        'elk.edgeLabels.placement': 'CENTER',
      },
      children: [
        { id: 'a', width: NODE_WIDTH, height: NODE_HEIGHT },
        { id: 'b', width: NODE_WIDTH, height: NODE_HEIGHT },
      ],
      // 恒等射と、存在しない文書を指す関係は渡さない。名前の幅は 7 * 文字数 + 8
      edges: [
        {
          id: 'm1',
          sources: ['a'],
          targets: ['b'],
          labels: [{ id: 'm1-label', text: 'depends', width: 7 * 7 + 8, height: 16 }],
        },
      ],
    })
  })

  it('文書がなければ ELK を呼ばない', async () => {
    const { elk, calls } = fakeElk({ id: 'g1' })

    await layoutGraph({ id: 'e', name: 'E', objects: [], morphisms: [{ ...graph.morphisms[1] }] }, elk)

    expect(calls).toHaveLength(0)
  })
})

describe('layoutGraph が ELK の結果から作る画面の形', () => {
  it('位置、経路、名前の中心を取り出し、節点と矢印の属性を付ける', async () => {
    const { elk } = fakeElk({
      id: 'g1',
      children: [
        { id: 'a', x: 10, y: 20 },
        { id: 'b', x: 300, y: 40 },
      ],
      edges: [
        {
          id: 'm1',
          sources: ['a'],
          targets: ['b'],
          sections: [
            {
              id: 's',
              startPoint: { x: 1, y: 2 },
              bendPoints: [{ x: 3, y: 4 }],
              endPoint: { x: 5, y: 6 },
            },
          ],
          labels: [{ id: 'm1-label', x: 100, y: 200, width: 20, height: 10 }],
        },
      ],
    })

    const layout = await layoutGraph(graph, elk)

    expect(layout.nodes).toEqual([
      {
        id: 'a',
        position: { x: 10, y: 20 },
        width: NODE_WIDTH,
        height: NODE_HEIGHT,
        data: { label: 'A文書', domain: 'infra' },
        sourcePosition: 'right',
        targetPosition: 'left',
      },
      {
        id: 'b',
        position: { x: 300, y: 40 },
        width: NODE_WIDTH,
        height: NODE_HEIGHT,
        data: { label: 'B文書', domain: 'app' },
        sourcePosition: 'right',
        targetPosition: 'left',
      },
    ])
    expect(layout.edges).toEqual([
      {
        id: 'm1',
        type: 'routed',
        source: 'a',
        target: 'b',
        label: 'depends',
        markerEnd: { type: 'arrowclosed', width: 18, height: 18 },
        data: {
          points: [
            { x: 1, y: 2 },
            { x: 3, y: 4 },
            { x: 5, y: 6 },
          ],
          labelPosition: { x: 110, y: 205 },
        },
      },
    ])
    expect(layout.omittedIdentities).toBe(1)
  })

  it('折れ点がなければ始点と終点だけ、名前の大きさがなければ左上の点を使う', async () => {
    const { elk } = fakeElk({
      id: 'g1',
      children: [],
      edges: [
        {
          id: 'm1',
          sources: ['a'],
          targets: ['b'],
          sections: [{ id: 's', startPoint: { x: 1, y: 2 }, endPoint: { x: 5, y: 6 } }],
          labels: [{ id: 'm1-label', x: 7, y: 8 }],
        },
      ],
    })

    const { edges } = await layoutGraph(graph, elk)

    expect(edges[0].data).toEqual({
      points: [
        { x: 1, y: 2 },
        { x: 5, y: 6 },
      ],
      labelPosition: { x: 7, y: 8 },
    })
  })

  it('x か y のどちらかが欠けた名前の場所は使わない', async () => {
    const onlyX = fakeElk({
      id: 'g1',
      edges: [{ id: 'm1', sources: ['a'], targets: ['b'], labels: [{ id: 'l', x: 7, width: 2, height: 2 }] }],
    })
    const onlyY = fakeElk({
      id: 'g1',
      edges: [{ id: 'm1', sources: ['a'], targets: ['b'], labels: [{ id: 'l', y: 7, width: 2, height: 2 }] }],
    })

    const x = await layoutGraph(graph, onlyX.elk)
    const y = await layoutGraph(graph, onlyY.elk)

    expect(x.edges[0].data!.labelPosition).toBeUndefined()
    expect(y.edges[0].data!.labelPosition).toBeUndefined()
  })

  it('ELK が位置も経路も返さなくても、原点と空の経路で組み立てる', async () => {
    for (const result of [
      { id: 'g1' },
      { id: 'g1', children: [{ id: 'a' }], edges: [{ id: 'm1', sources: ['a'], targets: ['b'] }] },
      { id: 'g1', edges: [{ id: 'm1', sources: ['a'], targets: ['b'], labels: [], sections: [] }] },
    ]) {
      const { elk } = fakeElk(result)

      const { nodes, edges } = await layoutGraph(graph, elk)

      expect(nodes.map((n) => n.position)).toEqual([
        { x: 0, y: 0 },
        { x: 0, y: 0 },
      ])
      expect(edges[0].data).toEqual({ points: [] })
    }
  })

  it('節点に x か y が欠けるときは、欠けた側だけ 0 にする', async () => {
    const { elk } = fakeElk({
      id: 'g1',
      children: [
        { id: 'a', x: 5 },
        { id: 'b', y: 6 },
      ],
    })

    const { nodes } = await layoutGraph(graph, elk)

    expect(nodes.map((n) => n.position)).toEqual([
      { x: 5, y: 0 },
      { x: 0, y: 6 },
    ])
  })
})
