package dev.catdoc.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.catdoc.domain.testing.DomainGenerators;
import dev.catdoc.domain.testing.DomainGenerators.TraceSetup;
import dev.catdoc.domain.testing.Gen;
import dev.catdoc.domain.testing.Pbt;
import dev.catdoc.domain.testing.Statistics;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 追跡の性質。結果は、このクラスの中に書いたオラクル(関手の objectMapping を順に引き、なければそこで止める)と比べる。
 * オラクルは TraceabilityService も Functor.mapObject も呼ばない。
 */
class TraceabilityServiceProperties {

    private static final int TRIES = 1000;

    private static final Gen<TraceSetup> CHAINED = DomainGenerators.chainedTraces();
    private static final Gen<TraceSetup> BROKEN = DomainGenerators.brokenTraces();

    // ---- つながった列 ----

    @Test
    void 行は元のカテゴリの文書ごとに1つで_順も同じ() {
        Pbt.forAll("行は元のカテゴリの文書ごとに1つで_順も同じ", TRIES, CHAINED, s -> {
            var trace = TraceabilityService.trace(s.start(), s.chain());
            assertThat(trace.rows().stream().map(Traceability.Row::objectId).toList())
                    .isEqualTo(s.start().objects().stream().map(CategoryObject::id).toList());
        });
    }

    @Test
    void 各行の対応先はオラクルと同じ() {
        Pbt.forAll("各行の対応先はオラクルと同じ", TRIES, CHAINED, s -> {
            var trace = TraceabilityService.trace(s.start(), s.chain());
            report(s);
            for (var row : trace.rows()) {
                assertThat(row.mappedObjectIds()).isEqualTo(follow(row.objectId(), s.chain()));
            }
        });
    }

    @Test
    void 完了は_対応先の数が関手の数と同じときだけ() {
        Pbt.forAll("完了は_対応先の数が関手の数と同じときだけ", TRIES, CHAINED, s -> {
            var trace = TraceabilityService.trace(s.start(), s.chain());
            report(s);
            for (var row : trace.rows()) {
                assertThat(row.complete())
                        .isEqualTo(follow(row.objectId(), s.chain()).size() == s.chain().size());
                assertThat(row.mappedObjectIds().size()).isLessThanOrEqualTo(s.chain().size());
            }
        });
    }

    @Test
    void 関手のIDは列の順() {
        Pbt.forAll("関手のIDは列の順", TRIES, CHAINED, s -> {
            var trace = TraceabilityService.trace(s.start(), s.chain());
            var ids = s.chain().stream().map(Functor::id).toList();
            // 2本以上の列で、ID が並べ替えても同じ順になる列ばかりだと、並べ替える実装を見逃す
            if (ids.size() >= 2) {
                Statistics.label("関手の ID が昇順でない").collect(!ids.equals(ids.stream().sorted().toList()))
                        .atLeast(true, 20);
            }
            assertThat(trace.functorIds()).isEqualTo(ids);
        });
    }

    // ---- つながらない列 ----

    @Test
    void つながらない列はどれもIllegalArgumentException() {
        Pbt.forAll("つながらない列はどれもIllegalArgumentException", TRIES, BROKEN, s -> {
            var kind = brokenKind(s);
            Statistics.label("つながらない列の種類").collect(kind)
                    .atLeast("空の列", 5).atLeast("最初の関手の元が違う", 5).atLeast("途中の関手がつながらない", 5);
            assertThatThrownBy(() -> TraceabilityService.trace(s.start(), s.chain()))
                    .isInstanceOf(IllegalArgumentException.class);
        });
    }

    // ---- 生成した入力の偏りの確認 ----

    /** 行ごとに、最後まで届いたか途中で切れたかを数え、どちらも一定以上出ることを確かめる。 */
    private static void report(TraceSetup s) {
        var label = Statistics.label("行が最後まで届く").atLeast(true, 10).atLeast(false, 10);
        for (var object : s.start().objects()) {
            label.collect(follow(object.id(), s.chain()).size() == s.chain().size());
        }
    }

    /** 列がつながらない理由を、列そのものから決める。つながっていれば落とす。 */
    private static String brokenKind(TraceSetup s) {
        var chain = s.chain();
        if (chain.isEmpty()) {
            return "空の列";
        }
        if (!chain.get(0).sourceCategory().equals(s.start().id())) {
            return "最初の関手の元が違う";
        }
        for (int i = 1; i < chain.size(); i++) {
            if (!chain.get(i - 1).targetCategory().equals(chain.get(i).sourceCategory())) {
                return "途中の関手がつながらない";
            }
        }
        throw new AssertionError("つながらない列のはずが、つながっている: " + chain);
    }

    // ---- オラクル ----

    /** 文書 id から関手の対応を順に引く。対応がなければそこで止める。 */
    private static List<String> follow(String objectId, List<Functor> chain) {
        var reached = new ArrayList<String>();
        var current = objectId;
        for (var functor : chain) {
            var next = functor.objectMapping().get(current);
            if (next == null) {
                break;
            }
            current = next;
            reached.add(current);
        }
        return reached;
    }
}
