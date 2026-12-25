package com.linyi.pighealth.clinical.mapper;
import com.linyi.pighealth.clinical.vo.CaseDiseaseView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.*;

@Mapper
public interface CaseDiseaseMapper {
    UUID ownedCase(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);
    UUID lockOwnedCase(@Param("farm") UUID farm, @Param("id") UUID id, @Param("actor") UUID actor);
    boolean isOpen(@Param("farm") UUID farm,@Param("id") UUID id,@Param("round") UUID round,@Param("actor") UUID actor);
    UUID currentConfirmation(@Param("round") UUID round);
    List<CaseDiseaseView.Option> options();
    boolean available(@Param("id") UUID id);
    List<CaseDiseaseView.Assessment> caseHistory(@Param("farm") UUID farm,@Param("id") UUID id);
    List<CaseDiseaseView.Assessment> history(@Param("farm") UUID farm,@Param("round") UUID round);
    UUID insert(@Param("farm") UUID farm,@Param("id") UUID id,@Param("round") UUID round,@Param("revision") int revision,
      @Param("classification") String classification,@Param("catalog") UUID catalog,@Param("confirmation") UUID confirmation,
      @Param("actor") UUID actor,@Param("reason") String reason);
}
