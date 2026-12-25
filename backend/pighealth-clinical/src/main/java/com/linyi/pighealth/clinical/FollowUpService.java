package com.linyi.pighealth.clinical;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import com.linyi.pighealth.clinical.mapper.FollowUpServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class FollowUpService {
    record Review(
            String findings,
            String remaining,
            String nextSteps,
            String decision,
            String conclusion,
            String summary,
            String reason) {}

    private final Access access;
    private final FollowUpServiceMapper mapper;

    FollowUpService(Access access, FollowUpServiceMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    public UUID apply(UUID farm, UUID id, String action, Review body) {
        var s = access.farm(farm, true);
        var user = s.user();
        access.requireWeb(user);
        return access.command(
                user,
                farm,
                body,
                null,
                () -> {
                    var k =
                            mapper.findOwnedCase(farm, id, user.id())
                                    .stream()
                                    .findFirst()
                                    .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
                    long version = access.version();
                    if (action.equals("follow-ups"))
                        require("REVIEW".equals(k.get("phase")), 409, "REVIEW_REQUIRED");
                    if (action.equals("close"))
                        require("READY".equals(k.get("phase")), 409, "REVIEW_REQUIRED");
                    require(
                            mapper.bumpCaseVersion(id, version)
                                    == 1,
                            412,
                            "VERSION_MISMATCH");
                    var round = k.get("current_round_id");
                    if (action.equals("reopen")) {
                        require("CLOSED".equals(k.get("phase")), 409, "INVALID_TRANSITION");
                        UUID next =
                                mapper.insertRound(farm, id, (int) k.get("round_no") + 1, field(body.reason(), 240));
                        mapper.switchRound(next, id);
                        assess(id);
                        notifyReporters(id, "REOPEN", next);
                        return next;
                    }
                    require(!"CLOSED".equals(k.get("phase")), 409, "CASE_CLOSED");
                    if (action.equals("close"))
                        require(
                                Boolean.TRUE.equals(
                                        mapper.noOpenPrescription(id)),
                                409,
                                "RX_OPEN");
                    require(
                            mapper.noRemainingTasks(id),
                            409,
                            "TASKS_REMAIN");
                    require(
                            mapper.noPendingHistory(id),
                            409,
                            "HISTORY_PENDING");
                    if (action.equals("follow-ups")) {
                        String decision = field(body.decision(), 16);
                        require(
                                Set.of("READY", "CONTINUE").contains(decision),
                                422,
                                "INVALID_DECISION");
                        UUID review =
                                mapper.insertFollowUp(farm, id, (UUID) round, user.id(), field(body.findings(), 1000), field(body.remaining(), 1000), field(body.nextSteps(), 1000), decision, version + 1);
                        if (decision.equals("CONTINUE")) assess(id);
                        return review;
                    }
                    mapper.closeRound(field(body.conclusion(), 1000), field(body.summary(), 500), (UUID) round);
                    mapper.closeCaseWork(id);
                    mapper.cancelConsultWork(id);
                    mapper.revokeConsults(id);
                    notifyReporters(id, "CLOSE", (UUID) round);
                    return id;
                });
    }

    private void assess(UUID id) {
        mapper.reopenAssessment(id);
    }

    private void notifyReporters(UUID id, String action, UUID round) {
        mapper.notifyReporters("TRIAGE_CASE_" + action + "_" + round, id);
    }
}
