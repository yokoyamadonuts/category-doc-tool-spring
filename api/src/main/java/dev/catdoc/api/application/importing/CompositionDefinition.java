package dev.catdoc.api.application.importing;

/** 合成の表の1行。first の後に then を合成したものが result。欠けは組み立てで誤りにする。 */
public record CompositionDefinition(String first, String then, String result) {
}
