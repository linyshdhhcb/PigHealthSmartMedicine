package com.linyi.pighealth.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.UUID;

/** CNY per million tokens, keyed by immutable profile UUID. */
public record ProviderUsage(Long prompt, Long completion, BigDecimal cost) {
    private static Long count(JsonNode n) {
        return n.isIntegralNumber() && n.canConvertToLong() && n.longValue() >= 0 ? n.longValue() : null;
    }

    public static ProviderUsage read(JsonNode response, String purpose, UUID profile, String rates) {
        if (response == null) return new ProviderUsage(null,null,null);
        var u = response.path("usage");
        Long input = count(u.path("prompt_tokens"));
        Long output = count(u.path("completion_tokens"));
        if ("EMBEDDING".equals(purpose) && input != null && !u.has("completion_tokens")) output = 0L;
        var unknown = new ProviderUsage(input, output, null);
        if (input == null || output == null || profile == null) return unknown;
        if (u.has("total_tokens") && !java.util.Objects.equals(count(u.path("total_tokens")), input + output)) return unknown;
        String[] match = null;
        for (String rate : rates.split(";")) {
            var parts = rate.trim().split(":", -1);
            if (!profile.toString().equalsIgnoreCase(parts[0])) continue;
            if (match != null || parts.length != 3) return unknown;
            match = parts;
        }
        if (match == null) return unknown;
        String decimal = "[0-9]{1,6}([.][0-9]{1,6})?";
        if (!match[1].matches(decimal) || !match[2].matches(decimal)) return unknown;
        var cost = new BigDecimal(match[1]).multiply(BigDecimal.valueOf(input))
                .add(new BigDecimal(match[2]).multiply(BigDecimal.valueOf(output))).movePointLeft(6);
        return new ProviderUsage(input, output, cost);
    }
}
