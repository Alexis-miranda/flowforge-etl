package com.flowforge.etl.architecture;

import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Module boundaries of the target architecture (see docs/architecture.md).
 *
 * <p>Dependencies point inwards: executables (api, worker) → adapters (infra-postgres,
 * infra-rabbitmq, connectors, cash.infrastructure) → business (cash) → application → core.
 * The optional SQL Server adapter (flowforge-infra-sqlserver) is not part of the default
 * build, so it is not imported here.</p>
 */
class ModuleBoundaryRulesTest {

    private static final String CORE = "com.flowforge.etl.core..";
    private static final String APPLICATION = "com.flowforge.etl.application..";
    private static final String API = "com.flowforge.etl.api..";
    private static final String WORKER = "com.flowforge.etl.worker..";
    private static final String CASH = "com.flowforge.etl.cash..";
    private static final String CASH_INFRASTRUCTURE = "com.flowforge.etl.cash.infrastructure..";
    private static final String CONNECTORS = "com.flowforge.etl.connectors..";
    private static final String POSTGRES = "com.flowforge.etl.infra.postgres..";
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
    void applicationDependsOnlyOnTheJdkTheEngineAndItself() {
        ArchRule rule = classes().that().resideInAPackage(APPLICATION)
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..", CORE, APPLICATION)
                .because("use cases are tested with in-memory doubles and know no broker, SQL or framework");
        rule.check(ProductionClasses.all());
    }

    @Test
    void cashBusinessCodeDoesNotDependOnItsAdapters() {
        ArchRule rule = noClasses().that().resideInAPackage(CASH)
                .and().resideOutsideOfPackage(CASH_INFRASTRUCTURE)
                .should().dependOnClassesThat().resideInAnyPackage(
                        CASH_INFRASTRUCTURE, POSTGRES, RABBITMQ, "java.sql..", "javax.sql..")
                .because("Cash rules are wired to a database by the executables, not by themselves");
        rule.check(ProductionClasses.all());
    }

    @Test
    void executablesAreNotDependedOn() {
        ArchRule rule = noClasses().that().resideOutsideOfPackages(API, WORKER)
                .should().dependOnClassesThat().resideInAnyPackage(API, WORKER);
        rule.check(ProductionClasses.all());
    }

    @Test
    void apiAndWorkerDoNotDependOnEachOther() {
        ArchRule apiRule = noClasses().that().resideInAPackage(API)
                .should().dependOnClassesThat().resideInAPackage(WORKER);
        ArchRule workerRule = noClasses().that().resideInAPackage(WORKER)
                .should().dependOnClassesThat().resideInAPackage(API);
        apiRule.check(ProductionClasses.all());
        workerRule.check(ProductionClasses.all());
    }

    @Test
    void springIsOnlyUsedByTheExecutables() {
        ArchRule rule = noClasses().that().resideOutsideOfPackages(API, WORKER)
                .should().dependOnClassesThat().resideInAPackage("org.springframework..")
                .because("Spring is the wiring of the executables, not of the engine, business or adapters");
        rule.check(ProductionClasses.all());
    }

    @Test
    void adaptersDoNotDependOnEachOtherOrOnBusinessModules() {
        ArchRule postgres = noClasses().that().resideInAPackage(POSTGRES)
                .should().dependOnClassesThat().resideInAnyPackage(CASH, CONNECTORS, RABBITMQ, "com.rabbitmq..");
        ArchRule rabbit = noClasses().that().resideInAPackage(RABBITMQ)
                .should().dependOnClassesThat().resideInAnyPackage(CASH, CONNECTORS, POSTGRES, "java.sql..");
        ArchRule connectors = noClasses().that().resideInAPackage(CONNECTORS)
                .should().dependOnClassesThat().resideInAnyPackage(CASH, POSTGRES, RABBITMQ, APPLICATION);
        postgres.check(ProductionClasses.all());
        rabbit.check(ProductionClasses.all());
        connectors.check(ProductionClasses.all());
    }

    @Test
    void sqlServerIsNotPartOfTheDefaultBuild() {
        ArchRule rule = noClasses()
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.microsoft.sqlserver..", "com.flowforge.etl.infra.sqlserver..")
                .orShould().haveSimpleNameStartingWith("SqlServer")
                .because("SQL Server is an optional adapter built with -Psqlserver");
        rule.check(ProductionClasses.all());
    }
}
