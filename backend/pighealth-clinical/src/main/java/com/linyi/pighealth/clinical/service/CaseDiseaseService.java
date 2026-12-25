package com.linyi.pighealth.clinical.service;
import com.linyi.pighealth.clinical.dto.CaseDiseaseRequests.Register;
import com.linyi.pighealth.clinical.mapper.CaseDiseaseMapper;
import com.linyi.pighealth.clinical.vo.CaseDiseaseView;
import com.linyi.pighealth.system.security.Access;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.linyi.pighealth.system.exception.ApiError.*;

@Service
@Transactional
public class CaseDiseaseService {
    private final CaseDiseaseMapper mapper;
    private final Access access;
    public CaseDiseaseService(CaseDiseaseMapper mapper, Access access) {
        this.mapper=mapper; this.access=access;
    }
    public CaseDiseaseView read(UUID farm, UUID id) {
        var s=access.farm(farm,false);
        access.requireWeb(s.user());
        UUID round=mapper.ownedCase(farm,id,s.user().id());
        require(round!=null,404,"NOT_FOUND");
        return new CaseDiseaseView(round,mapper.currentConfirmation(round),mapper.options(),mapper.caseHistory(farm,id));
    }
    public UUID register(UUID farm,UUID id, Register in) {
        var s=access.farm(farm,true);
        access.requireWeb(s.user());
        UUID round=mapper.lockOwnedCase(farm,id,s.user().id());
        require(round!=null,404,"NOT_FOUND");
        require(mapper.isOpen(farm,id,round,s.user().id()),409,"CASE_CLOSED");
        require(round.equals(in.roundId()),409,"CASE_ROUND_CHANGED");
        String reason=field(in.reason(),500);
        return access.command(s.user(),farm,in,"登记主要疾病分类",()-> {
            var history=mapper.history(farm,round);
            int revision=history.isEmpty()?0:history.getFirst().revision();
            require(revision==in.expectedRevision(),412,"VERSION_MISMATCH");
            require(Set.of("SUSPECTED","CONFIRMED","WITHDRAWN").contains(Objects.toString(in.classification(),"")),422,"INVALID_KIND");
            boolean withdrawn="WITHDRAWN".equals(in.classification());
            boolean confirmed="CONFIRMED".equals(in.classification());
            require(withdrawn == (in.catalogRevisionId()==null) && confirmed == (in.confirmationNoteId()!=null),422,"INVALID_REQUEST");
            require(!withdrawn || (!history.isEmpty() && !"WITHDRAWN".equals(history.getFirst().classification())),422,"INVALID_REQUEST");
            require(withdrawn || mapper.available(in.catalogRevisionId()),409,"DISEASE_CATALOG_CHANGED");
            require(!confirmed || in.confirmationNoteId().equals(mapper.currentConfirmation(round)),409,"CONFIRMATION_CHANGED");
            return mapper.insert(farm,id,round,revision+1,in.classification(),in.catalogRevisionId(),
                in.confirmationNoteId(),s.user().id(),reason);
        });
    }
}
