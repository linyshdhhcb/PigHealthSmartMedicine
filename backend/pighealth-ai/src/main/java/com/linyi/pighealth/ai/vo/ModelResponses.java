package com.linyi.pighealth.ai.vo;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed response models; never expose persistence entities directly. */
public final class ModelResponses {
    private ModelResponses() {}

    public record Ranked(int index, double score) {}
}
