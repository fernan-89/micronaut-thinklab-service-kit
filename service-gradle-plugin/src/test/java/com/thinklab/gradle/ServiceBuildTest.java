package com.thinklab.gradle;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Builds a small service the way a real one is built, with the kit of this same version. */
class ServiceBuildTest {

    @TempDir
    Path service;

    private void write(String file, String content) throws IOException {
        Path path = service.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    @BeforeEach
    void aService() throws IOException {
        write("settings.gradle", "rootProject.name = 'lab-service'\n");
        write("build.gradle", """
                plugins {
                    id 'com.thinklab.mongodb-service'
                }

                version = '0.1.0'
                """);
        write("src/main/java/com/thinklab/Application.java", """
                package com.thinklab;

                import com.thinklab.kit.startup.ServiceLauncher;

                public class Application {
                    public static void main(String[] args) {
                        ServiceLauncher.run(Application.class, args);
                    }
                }
                """);
        write("src/main/java/com/thinklab/domain/NothingLeftException.java", """
                package com.thinklab.domain;

                import com.thinklab.kit.domain.BusinessException;

                public class NothingLeftException extends BusinessException {
                    public NothingLeftException() {
                        super("ERR-LAB-00409", "There is nothing left.");
                    }
                }
                """);
        write("src/test/java/com/thinklab/domain/NothingLeftExceptionTest.java", """
                package com.thinklab.domain;

                import com.thinklab.kit.test.ErrorContract;
                import io.micronaut.http.HttpStatus;
                import org.junit.jupiter.api.Test;

                class NothingLeftExceptionTest {
                    @Test
                    void isAConflict() {
                        ErrorContract.assertAnswered(new NothingLeftException(), HttpStatus.CONFLICT, "ERR-LAB-00409");
                    }
                }
                """);
        write("src/integrationTest/java/com/thinklab/DatabaseIT.java", """
                package com.thinklab;

                import com.mongodb.reactivestreams.client.MongoClient;
                import com.thinklab.kit.test.Containers;

                class DatabaseIT {
                    String uri() {
                        return MongoClient.class.getName() + Containers.mongoUri("lab_it");
                    }
                }
                """);
    }

    private GradleRunner gradle(String... arguments) {
        String[] all = new String[arguments.length + 3];
        System.arraycopy(arguments, 0, all, 0, arguments.length);
        all[arguments.length] = "-Dmaven.repo.local=" + System.getProperty("test.repository");
        all[arguments.length + 1] = "--console=plain";
        all[arguments.length + 2] = "--stacktrace";
        return GradleRunner.create().withProjectDir(service.toFile()).withPluginClasspath().withArguments(all);
    }

    @Test
    @DisplayName("a service with two lines of build compiles, tests, meets the coverage gate and is packaged with the kit")
    void builds() throws IOException {
        // The suite that needs Docker is compiled here; the kit's own integration tests run its containers.
        BuildResult result = gradle("check", "installDist", "compileIntegrationTestJava", "-x", "integrationTest").build();

        assertEquals(TaskOutcome.SUCCESS, result.task(":jacocoTestCoverageVerification").getOutcome());
        assertEquals(TaskOutcome.SUCCESS, result.task(":compileIntegrationTestJava").getOutcome());
        try (var jars = Files.list(service.resolve("build/install/lab-service/lib"))) {
            var names = jars.map(jar -> jar.getFileName().toString()).toList();
            assertTrue(names.stream().anyMatch(name -> name.startsWith("micronaut-thinklab-service-kit-")), names::toString);
            assertTrue(names.stream().noneMatch(name -> name.contains("test-fixtures") || name.contains("testcontainers") || name.contains("junit")),
                    () -> "tests leaked into the service: " + names);
        }
    }

    @Test
    @DisplayName("a line without a test stops the build")
    void coverageGate() throws IOException {
        write("src/main/java/com/thinklab/domain/Untested.java", """
                package com.thinklab.domain;

                public class Untested {
                    public int answer() {
                        return 42;
                    }
                }
                """);

        BuildResult result = gradle("check", "-x", "integrationTest").buildAndFail();

        assertTrue(result.getOutput().contains("Rule violated"), result.getOutput());
    }
}
