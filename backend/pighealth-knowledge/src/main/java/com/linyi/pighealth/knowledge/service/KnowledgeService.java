package com.linyi.pighealth.knowledge.service;

import com.linyi.pighealth.knowledge.storage.KnowledgeFormats;
import com.linyi.pighealth.knowledge.dto.KnowledgeRequests.Base;
import com.linyi.pighealth.knowledge.dto.KnowledgeRequests.Revision;
import static com.linyi.pighealth.system.exception.ApiError.*;
import com.linyi.pighealth.system.security.Access;
import org.springframework.http.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;

/** Public business service contract; persistence and transactions belong to the implementation. */
public interface KnowledgeService {
    UUID metadata(UUID farm, UUID id, com.linyi.pighealth.knowledge.dto.KnowledgeRequests.Metadata input);

    Access.User manager(UUID farm, boolean write);

    Object upload(UUID farm, MultipartFile file) throws java.io.IOException;

    ResponseEntity<?> download(UUID farm, UUID id, boolean preview, String encoding);

    KnowledgeFormats.Manifest formats(UUID farm);
    Object bases(UUID farm);

    UUID create(UUID farm, Base input);

    Object revisions(UUID farm, UUID base);

    Object register(UUID farm, UUID base, Revision input);

    Object job(UUID farm, UUID id);

    Object retry(UUID farm, UUID id);
}
