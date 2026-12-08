package com.swyp.vs;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** CONVENTIONS.md 2장의 의존성 규칙 1, 4, 5와 계층 규칙. 2, 3은 ModularityTest가 검증한다. */
@AnalyzeClasses(packages = "com.swyp.vs", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule 컨트롤러는_리포지토리를_호출하지_않는다 = noClasses()
            .that()
            .resideInAPackage("..controller..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..repository..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule common은_도메인을_참조하지_않는다 = noClasses()
            .that()
            .resideInAPackage("com.swyp.vs.common..")
            .should()
            .dependOnClassesThat(resideInAPackage("com.swyp.vs..").and(not(resideInAPackage("com.swyp.vs.common.."))))
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule 어떤_도메인도_admin을_참조하지_않는다 = noClasses()
            .that()
            .resideOutsideOfPackage("com.swyp.vs.admin..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("com.swyp.vs.admin..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule 서비스는_컨트롤러를_참조하지_않는다 = noClasses()
            .that()
            .resideInAPackage("..service..")
            .and()
            .resideInAPackage("com.swyp.vs..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("com.swyp.vs..controller..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule 리포지토리는_서비스와_컨트롤러를_참조하지_않는다 = noClasses()
            .that()
            .resideInAPackage("..repository..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("com.swyp.vs..service..", "com.swyp.vs..controller..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule 도메인_객체는_상위_계층과_DTO를_참조하지_않는다 = noClasses()
            .that()
            .resideInAPackage("com.swyp.vs.*.domain..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("com.swyp.vs..controller..", "com.swyp.vs..service..", "com.swyp.vs..dto..")
            .allowEmptyShould(true);
}
