package dev.catdoc.domain.testing;

import net.jqwik.api.lifecycle.AroundPropertyHook;
import net.jqwik.api.lifecycle.PropagationMode;
import net.jqwik.api.lifecycle.PropertyExecutionResult;
import net.jqwik.api.lifecycle.PropertyExecutor;
import net.jqwik.api.lifecycle.PropertyLifecycleContext;

/**
 * システムプロパティ catdoc.pbt.seed があれば、すべての jqwik のプロパティをその種で回す。
 * Gradle が環境変数 JQWIK_SEED から渡す。CI では決まった種に、手元では乱数の種になる。
 * {@code @Property(seed = ...)} で種を書いたプロパティはそのまま。
 * META-INF/services で登録するので、プロパティの側には何も書かない。
 */
public class SeedFromSystemProperty implements AroundPropertyHook {

    static final String KEY = "catdoc.pbt.seed";

    @Override
    public PropagationMode propagateTo() {
        return PropagationMode.ALL_DESCENDANTS;
    }

    @Override
    public PropertyExecutionResult aroundProperty(PropertyLifecycleContext context, PropertyExecutor property) {
        var seed = System.getProperty(KEY, "");
        if (!seed.isBlank() && context.attributes().seed().isEmpty()) {
            context.attributes().setSeed(seed.strip());
        }
        return property.execute();
    }
}
