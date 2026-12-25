package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import java.util.Arrays;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "jdocindex.directory=target/mapper-contract-test-index")
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class MapperContractTest {
    @Autowired SqlSessionFactory factory;

    @Test
    void businessMappersUseMybatisPlusAndHaveXmlStatements() {
        var config = factory.getConfiguration();
        assertThat(config).isInstanceOf(MybatisConfiguration.class);
        var mappers = config.getMapperRegistry().getMappers().stream()
                .filter(m -> m.getPackageName().startsWith("com.linyi.pighealth."))
                .sorted(java.util.Comparator.comparing(Class::getName)).toList();
        assertThat(mappers.size()).isGreaterThanOrEqualTo(44);
        int mapped = 0;
        for (var mapper : mappers) {
            for (var method : Arrays.stream(mapper.getDeclaredMethods())
                    .filter(m -> !m.isDefault() && !java.lang.reflect.Modifier.isStatic(m.getModifiers()))
                    .toList()) {
                String id = mapper.getName() + "." + method.getName();
                assertThat(config.hasStatement(id)).as(id).isTrue();
                assertThat(config.getMappedStatement(id).getResource()).as(id).contains(".xml");
                mapped++;
            }
        }
        assertThat(mapped).isGreaterThanOrEqualTo(619);
        System.out.printf("MyBatis-Plus project mappers=%d XML statements=%d%n", mappers.size(), mapped);
    }
}
