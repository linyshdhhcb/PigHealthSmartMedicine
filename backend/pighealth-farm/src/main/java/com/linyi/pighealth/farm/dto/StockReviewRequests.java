package com.linyi.pighealth.farm.dto;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Typed API request models. */
public final class StockReviewRequests {
    private StockReviewRequests() {}

    public record Decision(String status, String snapshot, String reason) {}
}
