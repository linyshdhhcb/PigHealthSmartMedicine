package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.*;
import javax.sql.DataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.*;

@SpringBootTest(properties = "jdocindex.directory=target/mapper-contract-test-index")
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class ArchitectureContractTest {
    @Autowired DataSource dataSource;
    @Autowired ApplicationContext context;
    @Autowired SqlSessionFactory factory;

    @Test
    void allBusinessTablesAndColumnsHaveExactlyOneEntity() throws Exception {
        var actual = new TreeMap<String, Set<String>>();
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("""
                 select c.table_name,c.column_name from information_schema.columns c
                 join information_schema.tables t using(table_schema,table_name)
                 where c.table_schema='public' and t.table_type='BASE TABLE'
                   and c.table_name <> 'flyway_schema_history'
                 """);
             var rows = statement.executeQuery()) {
            while (rows.next())
                actual.computeIfAbsent(rows.getString(1), ignored -> new TreeSet<>()).add(rows.getString(2));
        }
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(TableName.class));
        var modeled = new TreeMap<String, Set<String>>();
        for (var candidate : scanner.findCandidateComponents("com.linyi.pighealth")) {
            var type = Class.forName(candidate.getBeanClassName());
            assertThat(type.getPackageName()).endsWith(".entity");
            var table = type.getAnnotation(TableName.class).value();
            var columns = new TreeSet<String>();
            for (var field : type.getDeclaredFields()) {
                var id = field.getAnnotation(TableId.class);
                var column = field.getAnnotation(TableField.class);
                assertThat(id != null || column != null).as(type + "." + field.getName()).isTrue();
                assertThat(columns.add(id != null ? id.value() : column.value())).isTrue();
            }
            assertThat(modeled.put(table, columns)).as("duplicate entity for %s", table).isNull();
        }
        assertThat(modeled).isEqualTo(actual);
        assertThat(modeled.size()).isGreaterThanOrEqualTo(96);
        System.out.printf("Entity schema contract: %d tables, %d columns%n",
                modeled.size(), modeled.values().stream().mapToInt(Set::size).sum());
    }

    @Test
    void controllersUseServiceLayerAndTypedRequests() {
        var controllers = context.getBeansWithAnnotation(RestController.class);
        assertThat(controllers.size()).isGreaterThanOrEqualTo(28);
        for (var bean : controllers.values()) {
            var type = AopUtils.getTargetClass(bean);
            assertThat(type.getPackageName()).as(type.getName()).endsWith(".controller");
            for (var field : type.getDeclaredFields())
                assertThat(field.getType().getName()).as(type + "." + field.getName())
                    .doesNotContain(".mapper.", "JdbcTemplate", "SqlSession", "DataSource");
            for (var method : type.getDeclaredMethods()) {
                assertThat(method.getReturnType().getName()).doesNotContain(".entity.");
                for (var parameter : method.getParameters())
                    if (parameter.isAnnotationPresent(RequestBody.class)
                        || parameter.isAnnotationPresent(ModelAttribute.class))
                        assertThat(parameter.getType().getPackageName())
                            .as(type + "." + method.getName()).endsWith(".dto");
            }
        }
        var implemented = new TreeSet<String>();
        for (var bean : context.getBeansWithAnnotation(org.springframework.stereotype.Service.class).values()) {
            var type = AopUtils.getTargetClass(bean);
            if (type.getPackageName().endsWith(".service.impl"))
                implemented.add(type.getPackageName().split("\\.")[3]);
        }
        assertThat(implemented).containsAll(List.of("system","farm","health","clinical","medicine","knowledge","ai"));
        System.out.printf("Layer contract: %d controllers, %d modules with service implementations%n",
                controllers.size(), implemented.size());
    }

    @Test
    void realMapperResultsUseEntityTypesAcrossAllDomains() {
        var entities = new TreeSet<String>();
        var projections = new TreeSet<String>();
        var cfg = factory.getConfiguration();
        for (var mapper : cfg.getMapperRegistry().getMappers()) {
            if (!mapper.getPackageName().startsWith("com.linyi.pighealth.")) continue;
            for (var method : mapper.getDeclaredMethods()) {
                var id = mapper.getName() + "." + method.getName();
                if (!cfg.hasStatement(id)) continue;
                for (var result : cfg.getMappedStatement(id).getResultMaps()) {
                    var type = result.getType();
                    if (type.getPackageName().endsWith(".entity"))
                        entities.add(type.getPackageName().split("\\.")[3]);
                    if (type.getPackageName().endsWith(".vo"))
                        projections.add(type.getName());
                }
            }
        }
        assertThat(entities).containsAll(List.of("system","farm","health","clinical","medicine","knowledge","ai"));
        assertThat(projections).hasSizeGreaterThanOrEqualTo(4);
    }
}
