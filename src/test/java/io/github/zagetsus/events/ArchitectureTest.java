package io.github.zagetsus.events;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import io.github.zagetsus.events.infrastructure.integration.participation.WaitlistRegistrationAdapter;
import io.github.zagetsus.events.waitlist.infrastructure.observability.WaitlistObservability;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
    private static final String BASE_PACKAGE = JavaEventsPlatformApplication.class.getPackageName();

    private static final String ROOT = BASE_PACKAGE + ".";
    private static final String SHARED = ROOT + "infrastructure.";
    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(JavaEventsPlatformApplication.class.getPackageName());

    @Test
    void domainDependsOnlyOnItsOwnDomainAndTheJdk() {
        for (String module : modulesWith("domain")) {
            classes()
                    .that()
                    .resideInAPackage(module + "domain..")
                    .should()
                    .onlyDependOnClassesThat()
                    .resideInAnyPackage("java..", module + "domain..")
                    .check(PRODUCTION);
        }
    }

    @Test
    void applicationDependsOnlyOnItsOwnCoreAndTheJdk() {
        for (String module : modulesWith("application")) {
            classes()
                    .that()
                    .resideInAPackage(module + "application..")
                    .should()
                    .onlyDependOnClassesThat()
                    .resideInAnyPackage("java..", module + "application..", module + "domain..")
                    .check(PRODUCTION);
        }
    }

    @Test
    void coreMustNotUseJdbc() {
        noClasses()
                .that()
                .resideInAnyPackage("..domain..", "..application..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("java.sql..", "javax.sql..")
                .check(PRODUCTION);
    }

    @Test
    void moduleInfrastructureUsesOnlyItsOwnModuleAndSharedObservability() {
        for (String module : modulesWith("infrastructure")) {
            classes()
                    .that()
                    .resideInAPackage(module + "infrastructure..")
                    .should()
                    .onlyDependOnClassesThat(describe(
                            "external libraries, " + module + " or shared observability",
                            target -> !internal(target)
                                    || target.getPackageName().startsWith(module)
                                    || target.getPackageName().equals(SHARED + "observability")))
                    .check(PRODUCTION);
        }
    }

    @Test
    void sharedInfrastructureConnectsModulesOnlyThroughIntegrationAdapters() {
        for (var source : PRODUCTION) {
            if (!source.getPackageName().startsWith(SHARED)) {
                continue;
            }
            for (var dependency : source.getDirectDependenciesFromSelf()) {
                var target = dependency.getTargetClass();
                if (internal(target) && !target.getPackageName().startsWith(SHARED)) {
                    assertTrue(integrationContract(source, target), dependency::getDescription);
                }
            }
        }
    }

    private static boolean integrationContract(JavaClass source, JavaClass target) {
        // The promotion adapter records successful promotion after transaction completion.
        if (source.isEquivalentTo(WaitlistRegistrationAdapter.class)
                && target.isEquivalentTo(WaitlistObservability.class)) {
            return true;
        }

        if (!target.getPackageName().startsWith(ROOT)) {
            return false;
        }

        String contract = target.getPackageName().substring(ROOT.length());

        if (source.getPackageName().equals(SHARED + "integration.participation")) {
            return contract.matches("(event|registration|waitlist)\\.(application\\.port\\.out|domain\\.model)");
        }

        if (source.getPackageName().equals(SHARED + "integration.messaging")) {
            return contract.matches("(event|registration|waitlist)\\.(application\\.port\\.out|domain\\.model)")
                    || contract.equals("messaging.application.port.out")
                    || contract.equals("messaging.application.model");
        }

        return false;
    }

    private static boolean internal(JavaClass type) {
        String packageName = type.getPackageName();

        return packageName.equals(BASE_PACKAGE) || packageName.startsWith(ROOT);
    }

    private static Set<String> modulesWith(String layer) {
        return PRODUCTION.stream()
                .map(JavaClass::getPackageName)
                .filter(name -> name.startsWith(ROOT))
                .map(name -> name.substring(ROOT.length()))
                .filter(name -> name.matches("[^.]+\\." + layer + "(\\..*)?"))
                .map(name -> ROOT + name.substring(0, name.indexOf('.') + 1))
                .collect(Collectors.toSet());
    }
}
