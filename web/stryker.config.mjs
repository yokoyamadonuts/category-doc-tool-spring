// 画面の純粋なロジックだけを変異させる。React の部品とテストは対象外。
// fast-check の種は固定して、生き残った変異を再現できるようにする(src/test/fastcheck.ts が FC_SEED を読む)。
process.env.FC_SEED ??= '20261130'

/** @type {import('@stryker-mutator/api/core').PartialStrykerOptions} */
export default {
  testRunner: 'vitest',
  plugins: ['@stryker-mutator/vitest-runner'],
  vitest: { configFile: 'vite.config.ts' },
  mutate: [
    'src/features/graph/layout.ts',
    'src/features/traceability/chain.ts',
    'src/features/verification/summary.ts',
    'src/api/queryClient.ts',
  ],
  reporters: ['clear-text', 'html', 'json'],
  htmlReporter: { fileName: 'reports/mutation/index.html' },
  jsonReporter: { fileName: 'reports/mutation/mutation.json' },
  // 砂場に写すと node_modules が砂場の外を指すリンクになり、Vite が elkjs の Worker の読み込みを拒む(Denied ID)。
  // そのため元の場所で変異を入れ、終わったら元に戻す。ついでに、TypeScript 7 にない JS の API
  // (parseConfigFileTextToJson)を Stryker が tsconfig の書き換えに使う処理も通らずに済む。
  inPlace: true,
  tempDirName: '.stryker-tmp',
  cleanTempDir: true,
  coverageAnalysis: 'perTest',
  // ELK を使う性質のテストは、変異を入れた状態では遅くなる
  timeoutMS: 30000,
  timeoutFactor: 3,
  thresholds: { high: 90, low: 80, break: 99 },
}
