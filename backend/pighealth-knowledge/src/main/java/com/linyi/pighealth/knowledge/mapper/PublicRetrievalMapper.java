package com.linyi.pighealth.knowledge.mapper;

import com.linyi.pighealth.knowledge.vo.PublicPassage;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PublicRetrievalMapper {
    List<PublicPassage> candidates(@Param("terms") List<String> terms);

    Optional<PublicPassage> find(@Param("build") UUID build, @Param("chunk") UUID chunk);

    List<PublicPassage> current(@Param("hits") List<PublicPassage> hits);
}
