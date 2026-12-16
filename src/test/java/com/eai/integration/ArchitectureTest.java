package com.eai.integration;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "com.eai.integration", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String DOMAIN = "com.eai.integration.domain..";
    private static final String APPLICATION = "com.eai.integration.application..";
    private static final String SERVICE = "com.eai.integration.application.service..";
    private static final String CONFIG = "com.eai.integration.config..";
    private static final String ADAPTER = "com.eai.integration.adapter..";
    private static final String WEB = "com.eai.integration.adapter.in.web..";
    private static final String EVENT_IN = "com.eai.integration.adapter.in.event..";
    private static final String EVENT_OUT = "com.eai.integration.adapter.out.event..";
    private static final String FILE_OUT = "com.eai.integration.adapter.out.file..";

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
                            javaClass -> javaClass.getPackageName().startsWith("org.springframework")
                                    && !javaClass.getPackageName().startsWith("org.springframework.stereotype")))
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule inboundAdaptersDoNotDependOnOutboundAdapters = noClasses()
            .that().resideInAnyPackage(WEB, EVENT_IN)
            .should().dependOnClassesThat().resideInAnyPackage(EVENT_OUT, FILE_OUT)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule outboundAdaptersDoNotDependOnInboundAdapters = noClasses()
            .that().resideInAnyPackage(EVENT_OUT, FILE_OUT)
            .should().dependOnClassesThat().resideInAnyPackage(WEB, EVENT_IN)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule adaptersDoNotDependOnServiceImplementations = noClasses()
            .that().resideInAPackage(ADAPTER)
            .should().dependOnClassesThat().resideInAPackage(SERVICE)
            .allowEmptyShould(true);
}
