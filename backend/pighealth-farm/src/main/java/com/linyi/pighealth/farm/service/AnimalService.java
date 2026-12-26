package com.linyi.pighealth.farm.service;

import com.linyi.pighealth.farm.dto.AnimalRequests.Link;
import com.linyi.pighealth.farm.dto.AnimalRequests.Registration;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.security.Access;

import com.linyi.pighealth.farm.mapper.AnimalServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class AnimalService {


    private final AnimalServiceMapper mapper;
    private final Access access;

    public AnimalService(Access access, AnimalServiceMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    public Object read(UUID farm, UUID id) {
        var scope = access.farm(farm, false);
        var actor = scope.user().id();
        var list =
                mapper.findAnimals(farm, id, scope.manager(), actor);
        if (id == null) return list;
        require(!list.isEmpty(), 404, "NOT_FOUND");
        var row = list.getFirst();
        row.put("weights", mapper.weights(farm, id, scope.manager(), actor));
        row.put(
                "history",
                mapper.findHistory(farm, id, scope.manager(), actor));
        row.put(
                "cases",
                mapper.findCases(actor, farm, id, scope.manager()));
        if ("ACTIVE".equals(row.get("status")))
            row.put(
                    "candidates",
                    mapper.findCandidates(farm, actor, id));
        return row;
    }

    public UUID weigh(UUID farm, UUID id, com.linyi.pighealth.farm.dto.AnimalRequests.Weight input) {
        var scope = access.farm(farm, true);
        scope.manage();
        access.requireWeb(scope.user());
        long version = access.version();
        var kg = input.kg();
        require(input.assignmentId() != null && kg != null && kg.signum() > 0 && kg.scale() <= 3
                        && kg.compareTo(java.math.BigDecimal.valueOf(100000)) < 0, 422, "INVALID_REQUEST");
        return access.command(scope.user(), farm, input, null, () -> {
            var weight = mapper.weigh(farm, id, version, scope.user().id(), input);
            require(weight != null, 412, "VERSION_MISMATCH");
            return weight;
        });
    }

    public UUID register(UUID farm, Registration input) {
        var s = access.farm(farm, true);
        s.manage();
        access.requireWeb(s.user());
        return access.command(
                s.user(),
                farm,
                input,
                null,
                () -> {
                    String tag = field(input.earTag(), 60);
                    require(
                            tag.codePoints().noneMatch(Character::isISOControl),
                            422,
                            "INVALID_ANIMALS");
                    require(
                            !mapper.checkCapacity(farm, input.batchId(), input.penId(), input.locationVersion())
                                    .isEmpty(),
                            409,
                            "TAG_CAPACITY");
                    var ids =
                            mapper.insertAnimal(farm, tag);
                    require(!ids.isEmpty(), 409, "TAG_EXISTS");
                    UUID id = ids.getFirst();
                    mapper.insertAssignment(farm, id, input.batchId(), input.penId());
                    return id;
                });
    }

    public UUID link(UUID farm, UUID id, Link input) {
        var u = access.farm(farm, true).user();
        access.requireWeb(u);
        return access.command(
                u,
                farm,
                input,
                null,
                () -> {
                    require(
                            !mapper.checkVetAccess(farm, id, u.id())
                                    .isEmpty(),
                            404,
                            "NOT_FOUND");
                    var matches =
                            mapper.findCaseAssignment(farm, u.id(), id, input.caseId(), input.incidentId());
                    require(matches.size() == 1, 404, "NOT_FOUND");
                    require(
                            !mapper.checkVersion(id, access.version())
                                    .isEmpty(),
                            412,
                            "VERSION_MISMATCH");
                    var links =
                            mapper.linkCase(farm, id, matches.getFirst(), input.caseId(), input.incidentId(), u.id());
                    require(!links.isEmpty(), 409, "ANIMAL_LINKED");
                    mapper.incrementVersion(id);
                    return links.getFirst();
                });
    }
}
