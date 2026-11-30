package dev.catdoc.api.application.importing;

import java.util.Map;

public record MorphismDefinition(String id, String name, String source, String target, Boolean identity,
        Map<String, Object> metadata) {

    public MorphismDefinition {
        identity = identity != null && identity;
        metadata = Lists.orEmpty(metadata);
    }
}
