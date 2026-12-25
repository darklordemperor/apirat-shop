package com.apirat.shop.user;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CleanArchitectureTest {

    private static JavaClasses importedClasses;

    @BeforeAll
    static void setUp() {
        importedClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.apirat.shop.user");
    }

    @Test
    void domainMustRemainPureJavaWithoutSpringOrOuterLayerDependencies() {
        noClasses()
                .that()
                .resideInAPackage("..domain..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "org.springframework..",
                        "jakarta..",
                        "..application..",
                        "..infrastructure..",
                        "..presentation..")
                .allowEmptyShould(true)
                .check(importedClasses);
    }

    @Test
    void applicationMustNotDependOnInfrastructureOrPresentation() {
        noClasses()
                .that()
                .resideInAPackage("..application..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("org.springframework..", "..infrastructure..", "..presentation..")
                .allowEmptyShould(true)
                .check(importedClasses);
    }

    @Test
    void domainExceptionsShouldExtendRuntimeException() {
        classes()
                .that()
                .resideInAPackage("..domain.exception..")
                .and()
                .areNotInterfaces()
                .should()
                .beAssignableTo(RuntimeException.class)
                .allowEmptyShould(true)
                .check(importedClasses);
    }
}
