/// <reference types="node" />
import fc from 'fast-check'

// CI では FC_SEED で種を固定する。手元では未指定で、実行ごとに乱数の種が変わる。
// 失敗すると fast-check が seed と path を出すので、FC_SEED にその seed を入れれば再現できる。
const seed = process.env.FC_SEED
if (seed !== undefined && seed !== '') fc.configureGlobal({ seed: Number(seed) })
