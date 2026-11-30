import type { Schemas } from '../../api/queries'

/** 検証の結果の要約。誤りと警告は、カテゴリ・関手・自然変換のすべての項目を合わせて数える。 */
export function summarize(report: Schemas['VerificationReport']): { text: string } {
  const entries = [...report.categories, ...report.functors, ...report.naturalTransformations]
  const errors = entries.reduce((sum, e) => sum + e.errors.length, 0)
  const warnings = entries.reduce((sum, e) => sum + e.warnings.length, 0)
  const verdict = report.valid ? 'すべての検証を通りました' : `誤りが ${errors} 件あります`
  return { text: warnings > 0 ? `${verdict}。警告が ${warnings} 件あります` : verdict }
}
