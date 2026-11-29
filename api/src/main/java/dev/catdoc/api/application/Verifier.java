package dev.catdoc.api.application;

/** プロジェクトのカテゴリ、関手、自然変換が公理を満たすかを確かめる口。判定と誤りの文言は実装が決める。 */
public interface Verifier {

    /** @throws VerifierFailedException 検証そのものができなかったとき */
    VerificationReport verify(ProjectGraph graph);
}
