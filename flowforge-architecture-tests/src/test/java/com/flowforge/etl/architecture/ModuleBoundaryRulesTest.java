package com.flowforge.etl.architecture;

import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.freeze.FreezingArchRule.freeze;

/**
 * Module boundaries of the target architecture (see docs/architecture.md).
 *
 * <p>Rules wrapped in {@code freeze(...)} are not satisfied yet: their current violations are
 * recorded in {@code src/test/resources/archunit_store} and only new violations fail. Each
 * refactoring phase removes entries; the store must be empty at the end of the refactor.
 * Rules without {@code freeze} already hold and must keep holding.
 */
class ModuleBoundaryRulesTest {

    private static final String CORE = "com.flowforge.etl.core..";
    private static final String API = "com.flowforge.etl.api..";
    private static final String CASH = "com.flowforge.etl.cash..";
    private static final String CONNECTORS = "com.flowforge.etl.connectors..";
    private static final String APPLICATION = "com.flowforge.etl.application..";
    private static final String RABBITMQ = "com.flowforge.etl.infra.rabbitmq..";

    @Test
    void coreDependsOnlyOnTheJdkAndItself() {
        ArchRule rule = classes().that().resideInAPackage(CORE)
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..", CORE)
                .because("the engine must stay reusable and testable without any infrastructure");
        rule.check(ProductionClasses.all());
    }

    @Test
    void coreDoesNotUseJdbc() {
        ArchRule rule = noClasses().that().resideInAPackage(CORE)
                .should().dependOnClassesThat().resideInAnyPackage("java.sql..", "javax.sql..")
                .because("persistence belongs to adapters behind the engine's ports");
        rule.check(ProductionClasses.all());
    }

    @Test
    void coreHasNoCashTypes() {
        ArchRule rule = noClasses().that().resideInAPackage(CORE)
                .should().haveSimpleNameContaining("Cash")
                .because("Cash is a business module built on the engine, not part of it");
        rule.check(ProductionClasses.all());
    }

    @Test
    void coreHasNoCashOperations() {
        ArchRule rule = noClasses().that().resideInAPackage(CORE)
                .should().dependOnClassesThat().haveSimpleNameContaining("Cash")
                .because("engine contracts must not expose Cash records or queries");
        rule.check(ProductionClasses.all());
    }

    @Test
    void onlyTheApiDependsOnTheApi() {
        ArchRule rule = noClasses().that().resideOutsideOfPackage(API)
                .should().dependOnClassesThat().resideInAPackage(API);
        rule.check(ProductionClasses.all());
    }

    @Test
    void springIsOnlyUsedByTheApi() {
        ArchRule rule = noClasses().that().resideOutsideOfPackage(API)
                .should().dependOnClassesThat().resideInAPackage("org.springframework..")
                .because("Spring is the wiring of the executables, not of the engine or business modules");
        rule.check(ProductionClasses.all());
    }

    @Test
    void applicationDependsOnlyOnTheJdkTheEngineAndItself() {
        ArchRule rule = classes().that().resideInAPackage(APPLICATION)
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..", CORE, APPLICATION)
                .because("use cases are tested with in-memory doubles and know no broker, SQL or framework");
        rule.check(ProductionClasses.all());
    }

    @Test
    void rabbitMqAdapterDoesNotDependOnOtherAdaptersOrBusinessModules() {
        ArchRule rule = noClasses().that().resideInAPackage(RABBITMQ)
                .should().dependOnClassesThat().resideInAnyPackage(CONNECTORS, CASH, API);
        rule.check(ProductionClasses.all());
    }

    @Test
    void databaseAdaptersDoNotDependOnTheBroker() {
        ArchRule rule = noClasses().that().resideInAPackage(CONNECTORS)
                .should().dependOnClassesThat().resideInAnyPackage(RABBITMQ, "com.rabbitmq..")
                .because("the outbox and the broker agree through the application's codec port");
        rule.check(ProductionClasses.all());
    }

    @Test
    void connectorsDoNotDependOnBusinessModules() {
        ArchRule rule = noClasses().that().resideInAPackage(CONNECTORS)
                .should().dependOnClassesThat().resideInAnyPackage(CASH, API);
        rule.check(ProductionClasses.all());
    }

    @Test
    void sqlServerDriverIsOnlyUsedBySqlServerAdapters() {
        ArchRule rule = noClasses().that().resideOutsideOfPackage("..sqlserver..")
                .and().haveSimpleNameNotStartingWith("SqlServer")
                .should().dependOnClassesThat().resideInAPackage("com.microsoft.sqlserver..")
                .because("SQL Server is an optional alternative adapter");
        rule.check(ProductionClasses.all());
    }

    @Test
    void sqlServerAdaptersLiveInSqlServerPackages() {
        ArchRule rule = freeze(noClasses().that().resideOutsideOfPackage("..sqlserver..")
                .should().dependOnClassesThat().haveSimpleNameStartingWith("SqlServer")
                .orShould().haveSimpleNameStartingWith("SqlServer")
                .because("the SQL Server alternative is moving to its own optional module"));
        rule.check(ProductionClasses.all());
    }
}
