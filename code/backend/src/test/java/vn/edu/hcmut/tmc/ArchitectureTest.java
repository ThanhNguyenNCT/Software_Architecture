package vn.edu.hcmut.tmc;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Ranh giới module là test, không phải quy ước: vi phạm thì {@code ./mvnw verify} và CI đỏ.
 * Dùng làm bằng chứng cho Module view (T59) và SOLID (T60).
 */
class ArchitectureTest {

    private static final String ROOT = "vn.edu.hcmut.tmc";

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    /**
     * Spring Modulith: mỗi package con trực tiếp của vn.edu.hcmut.tmc là một module; module khác chỉ
     * được dùng package gốc (API) của nó, không vào package con (internal), và không có vòng phụ thuộc.
     */
    @Test
    void modulesRespectBoundaries() {
        ApplicationModules.of(TmcApplication.class).verify();
    }

    /** DIP: domain là Java thuần, không biết Spring hay JPA. */
    @Test
    void domainDoesNotDependOnFrameworks() {
        noClasses()
                .that().resideInAnyPackage(ROOT + ".qr.domain..", ROOT + ".attendance.domain..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("org.springframework..", "jakarta.persistence..", "org.hibernate..")
                .because("domain không được phụ thuộc framework (tech-stack 2.1)")
                .check(CLASSES);
    }

    /** attendance không được gọi vào bên trong qr (api/application/domain/infrastructure). */
    @Test
    void attendanceDoesNotAccessQrInternals() {
        noClasses()
                .that().resideInAPackage(ROOT + ".attendance..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(ROOT + ".qr.api..", ROOT + ".qr.application..", ROOT + ".qr.domain..",
                        ROOT + ".qr.infrastructure..")
                .because("attendance chỉ được dùng API công khai của qr (tech-stack 2.1)")
                .check(CLASSES);
    }
}
