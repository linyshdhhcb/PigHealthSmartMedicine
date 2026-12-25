package com.linyi.pighealth.knowledge.service;

import java.util.List;
import java.util.UUID;

/** Implemented by the AI module. Absence of a profile selects the lexical channel only. */
public interface KnowledgeModels {
    public List<float[]> embed(UUID profile, UUID farm, List<String> inputs);

    public boolean available(UUID profile, UUID farm);
}
