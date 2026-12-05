package dev.catdoc.domain.testing;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;

/** api の PBT(jqwik)が使う ID と名前の生成器。api を自前の仕組みに移すとき({@link DomainGenerators})に消す。 */
public final class DomainArbitraries {

    /** i と d と f と m と c を含めない。恒等射の "id-"、この生成器が付ける射の "m"、カテゴリの "c"、関手の "f" で始まる ID と、ランダムな ID が重ならない。 */
    public static final String ID_CHARS = DomainGenerators.ID_CHARS;

    private DomainArbitraries() {
    }

    /** 短くして、ID の重複が起きやすくする。 */
    public static Arbitrary<String> ids() {
        return Arbitraries.strings().withChars(ID_CHARS).ofMinLength(1).ofMaxLength(4);
    }

    public static Arbitrary<String> names() {
        return Arbitraries.strings().withChars(ID_CHARS + " ").ofMinLength(1).ofMaxLength(8)
                .filter(s -> !s.isBlank());
    }
}
