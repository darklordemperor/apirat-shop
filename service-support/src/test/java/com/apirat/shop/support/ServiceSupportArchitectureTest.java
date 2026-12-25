package com.apirat.shop.support;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class ServiceSupportArchitectureTest {

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.apirat.shop.support");

    /** Use cases of every service depend on the ports. */
    @Test
    void portsMustRemainPureJava() {
        noClasses()
                .that()
                .resideInAPackage("..port..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("org.springframework..", "jakarta..", "..messaging..", "..persistence..", "..web..")
                .check(classes);
    }

    @Test
    void knowsNoBusinessEvents() {
        noClasses()
                .should()
                .dependOnClassesThat()
                .haveNameMatching("com\\.apirat\\.shop\\.contracts\\.events\\.\\w+Event")
                .check(classes);
    }
}
