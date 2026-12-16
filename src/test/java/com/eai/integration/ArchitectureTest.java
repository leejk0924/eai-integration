package com.eai.integration;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "com.eai.integration", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String DOMAIN = "com.eai.integration.domain..";
    private static final String APPLICATION = "com.eai.integration.application..";
    private static final String PORT_IN = "com.eai.integration.application.port.in..";
    private static final String PORT_OUT = "com.eai.integration.application.port.out..";
    private static final String CONFIG = "com.eai.integration.config..";
    private static final String ADAPTER = "com.eai.integration.adapter..";
    private static final String ADAPTER_IN = "com.eai.integration.adapter.in..";
    private static final String ADAPTER_OUT = "com.eai.integration.adapter.out..";

    @ArchTest
    static final ArchRule domainDoesNotDependOnOuterLayers = noClasses()
            .that().resideInAPackage(DOMAIN)
            .should().dependOnClassesThat().resideInAnyPackage(APPLICATION, ADAPTER, CONFIG)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule domainDoesNotDependOnFrameworkOrJdbc = noClasses()
            .that().resideInAPackage(DOMAIN)
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "java.sql..", "javax.sql..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule applicationDoesNotDependOnAdapterOrConfig = noClasses()
            .that().resideInAPackage(APPLICATION)
            .should().dependOnClassesThat().resideInAnyPackage(ADAPTER, CONFIG)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule applicationDependsOnSpringStereotypeOnly = noClasses()
            .that().resideInAPackage(APPLICATION)
            .should().dependOnClassesThat(
                    describe(
                            "Spring 구현 타입(stereotype 제외)",
                            resideInAPackage("org.springframework..")
                                    .and(resideOutsideOfPackage("org.springframework.stereotype"))))
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule adaptersDoNotDependOnEachOther = slices()
            .matching("com.eai.integration.adapter.(*).(*)..")
            .should().notDependOnEachOther()
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule inboundAdaptersUseInboundPortsOnly = noClasses()
            .that().resideInAPackage(ADAPTER_IN)
            .should().dependOnClassesThat(
                    describe(
                            "application 중 port.in이 아닌 타입",
                            resideInAPackage(APPLICATION).and(resideOutsideOfPackage(PORT_IN))))
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule outboundAdaptersUseOutboundPortsOnly = noClasses()
            .that().resideInAPackage(ADAPTER_OUT)
            .should().dependOnClassesThat(
                    describe(
                            "application 중 port.out이 아닌 타입",
                            resideInAPackage(APPLICATION).and(resideOutsideOfPackage(PORT_OUT))))
            .allowEmptyShould(true);
}
