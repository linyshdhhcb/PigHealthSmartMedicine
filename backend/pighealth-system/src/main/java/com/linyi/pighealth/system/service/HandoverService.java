package com.linyi.pighealth.system.service;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.util.*;

/** Public business service contract; persistence and transactions belong to the implementation. */
public interface HandoverService {
    Object list(boolean platform);

    UUID propose(UUID farm, String target, String reason, boolean emergency);

    UUID respond(UUID id, String action, boolean platform);
}
