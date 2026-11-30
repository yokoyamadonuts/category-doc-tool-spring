package dev.catdoc.api.application;

/** 検証器が結果を返せなかった(異常終了、タイムアウト、読めない入力など)。検証の結果ではない。500 にあたる。 */
public class VerifierFailedException extends RuntimeException {

    public VerifierFailedException(String message) {
        super(message);
    }

    public VerifierFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
