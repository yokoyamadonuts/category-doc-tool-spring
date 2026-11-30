import { describe, it, expect, vi, beforeEach } from 'vitest'

// ELK の Worker 版を偽物に差し替えて、既定の ELK を作る手順(Worker で動かし、1度だけ作る)を確かめる。
const created = vi.hoisted(() => ({ options: [] as { workerFactory: () => unknown }[], layouts: 0 }))

vi.mock('elkjs/lib/elk-api.js', () => ({
  default: class {
    constructor(options: { workerFactory: () => unknown }) {
      created.options.push(options)
    }
    async layout() {
      created.layouts++
      return { id: 'g' }
    }
  },
}))
vi.mock('elkjs/lib/elk-worker.min.js?url', () => ({ default: '/elk-worker.js' }))

import { layoutGraph } from './layout'

const graph = { id: 'g', name: 'G', objects: [{ id: 'a', title: 'A', domain: 'd' }], morphisms: [] }

describe('layoutGraph の既定の ELK', () => {
  beforeEach(() => {
    vi.unstubAllGlobals()
  })

  // ELK を作るのは最初の呼び出しだけなので、Worker の作り方も同じテストの中で確かめる
  it('ELK の Worker の URL から Worker を作る ELK を、1度だけ作って使い回す', async () => {
    const urls: string[] = []
    vi.stubGlobal(
      'Worker',
      vi.fn(function (url: string) {
        urls.push(url)
      }),
    )

    await layoutGraph(graph)
    await layoutGraph(graph)

    expect(created.options).toHaveLength(1)
    expect(created.layouts).toBe(2)
    created.options[0].workerFactory()
    expect(urls).toEqual(['/elk-worker.js'])
  })
})
