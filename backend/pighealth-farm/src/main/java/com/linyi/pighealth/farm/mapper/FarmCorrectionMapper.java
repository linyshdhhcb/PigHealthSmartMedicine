package com.linyi.pighealth.farm.mapper;

import com.linyi.pighealth.farm.vo.CorrectionView.Change;
import com.linyi.pighealth.farm.vo.CorrectionView.Target;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FarmCorrectionMapper {
    record Scope(UUID farm, String kind, UUID target, UUID actor) {}
    record Command(Scope scope, Target subject, String replacement, String reason) {}
    Target target(Scope scope);
    List<Change> history(Scope scope);
    boolean conflicts(Command command);
    int updateOwner(Command command);
    UUID append(Command command);
}
