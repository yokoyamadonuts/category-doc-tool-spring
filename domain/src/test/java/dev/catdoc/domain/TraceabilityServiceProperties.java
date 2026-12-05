package dev.catdoc.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.catdoc.domain.testing.DomainArbitraries;
import dev.catdoc.domain.testing.DomainArbitraries.TraceSetup;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.statistics.Statistics;

/**
 * 追跡の性質。結果は、このクラスの中に書いたオラクル(関手の objectMapping を順に引き、なければそこで止める)と比べる。
 * オラクルは TraceabilityService も Functor.mapObject も呼ばない。
 */
class TraceabilityServiceProperties {

    @Provide
    Arbitrary<TraceSetup> chained() {
        return DomainArbitraries.chainedTraces();
    }

    @Provide
    Arbitrary<TraceSetup> broken() {
        return DomainArbitraries.brokenTraces();
    }

    // ---- つながった列 ----

    @Property
    void 行は元のカテゴリの文書ごとに1つで_順も同じ(@ForAll("chained") TraceSetup s) {
        var trace = TraceabilityService.trace(s.start(), s.chain());
        assertThat(trace.rows().stream().map(Traceability.Row::objectId).toList())
                .isEqualTo(s.start().objects().stream().map(CategoryObject::id).toList());
    }

    @Property
    void 各行の対応先はオラクルと同じ(@ForAll("chained") TraceSetup s) {
        var trace = TraceabilityService.trace(s.start(), s.chain());
        report(s, trace);
        for (var row : trace.rows()) {
            assertThat(row.mappedObjectIds()).isEqualTo(follow(row.objectId(), s.chain()));
        }
    }

    @Property
    void 完了は_最後の関手まで届いたときだけ(@ForAll("chained") TraceSetup s) {
        var trace = TraceabilityService.trace(s.start(), s.chain());
        report(s, trace);
        for (var row : trace.rows()) {
            assertThat(row.complete()).isEqualTo(row.mappedObjectIds().size() == s.chain().size());
            assertThat(row.mappedObjectIds().size()).isLessThanOrEqualTo(s.chain().size());
        }
    }

    @Property
    void 関手のIDは列の順(@ForAll("chained") TraceSetup s) {
        var trace = TraceabilityService.trace(s.start(), s.chain());
        assertThat(trace.functorIds()).isEqualTo(s.chain().stream().map(Functor::id).toList());
    }

    // ---- つながらない列 ----

    @Property
    void つながらない列はどれもIllegalArgumentException(@ForAll("broken") TraceSetup s) {
        var kind = brokenKind(s);
        Statistics.label("つながらない列の種類").collect(kind).coverage(c -> {
            c.check("空の列").percentage(p -> p >= 5);
            c.check("最初の関手の元が違う").percentage(p -> p >= 5);
            c.check("途中の関手がつながらない").percentage(p -> p >= 5);
        });
        assertThatThrownBy(() -> TraceabilityService.trace(s.start(), s.chain()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- 生成した入力の偏りの確認 ----

    /** 行ごとに、最後まで届いたか途中で切れたかを数え、どちらも一定以上出ることを確かめる。 */
    private static void report(TraceSetup s, Traceability trace) {
        for (var row : trace.rows()) {
            var complete = follow(row.objectId(), s.chain()).size() == s.chain().size();
            Statistics.label("行が最後まで届く").collect(complete).coverage(c -> {
                c.check(true).percentage(p -> p >= 10);
                c.check(false).percentage(p -> p >= 10);
            });
        }
    }

    private static String brokenKind(TraceSetup s) {
        if (s.chain().isEmpty()) {
            return "空の列";
        }
        return s.chain().get(0).sourceCategory().equals(s.start().id()) ? "途中の関手がつながらない"
                : "最初の関手の元が違う";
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
