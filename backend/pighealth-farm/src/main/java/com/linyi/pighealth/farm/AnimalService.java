package com.linyi.pighealth.farm;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;

import com.linyi.pighealth.farm.mapper.AnimalServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class AnimalService {
    record Registration(String earTag, UUID batchId, UUID penId, long locationVersion) {}

    record Link(UUID caseId, UUID incidentId) {}

    private final AnimalServiceMapper mapper;
    private final Access access;

    AnimalService(Access access, AnimalServiceMapper mapper) {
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
