package com.acme;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import javax.annotation.processing.Processor;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardLocation;

import org.intellij.lang.annotations.Language;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class ProcessImplTest {

    @Test
    void testImport() throws IOException {
        var messages = compile(new ProcessorImpl(), paths(Experimental.class, ExperimentalType1.class),
                new JavaSourceFromString("MyClass.java", """
                        package com.example;
                        
                        import com.acme.ExperimentalType1;
                        
                        class MyClass {
                            void doStuff() {
                                ExperimentalType1 it = new ExperimentalType1();
                            }
                        }
                        """));
        assertThat(messages, is(List.of("warning: com.acme.ExperimentalType1 is marked as EXPERIMENTAL")));
    }

    @Test
    void testWarningsField() throws IOException {
        var messages = compile(new ProcessorImpl(), paths(Experimental.class, ExperimentalType1.class),
                new JavaSourceFromString("MyClass.java", """
                        package com.example;
                        
                        class MyClass {
                            private final Object it = new com.acme.ExperimentalType1();
                        }
                        """));
        assertThat(messages, is(List.of("""
                /MyClass.java:4: warning: com.acme.ExperimentalType1 is marked as EXPERIMENTAL
                    private final Object it = new com.acme.ExperimentalType1();
                                         ^""")));
    }

    @Test
    void testSupressWarningsField() throws IOException {
        var messages = compile(new ProcessorImpl(), paths(Experimental.class, ExperimentalType1.class),
                new JavaSourceFromString("MyClass.java", """
                        package com.example;
                        
                        class MyClass {
                            @SuppressWarnings("helidon:api")
                            private final Object it = new com.acme.ExperimentalType1();
                        }
                        """));
        assertThat(messages, is(List.of()));
    }

    @Test
    void testSupressWarningsClass() throws IOException {
        var messages = compile(new ProcessorImpl(), paths(Experimental.class, ExperimentalType1.class),
                new JavaSourceFromString("MyClass.java", """
                        package com.example;
                        
                        @SuppressWarnings("helidon:api")
                        class MyClass {
                            private final Object it = new com.acme.ExperimentalType1();
                        }
                        """));
        assertThat(messages, is(List.of()));
    }

    @Test
    void testSupressWarningsPackage() throws IOException {
        var messages = compile(new ProcessorImpl(), paths(Experimental.class, ExperimentalType1.class),
                new JavaSourceFromString("package-info.java", """
                        @SuppressWarnings("helidon:api")
                        package com.example;
                        """),
                new JavaSourceFromString("MyClass.java", """
                        package com.example;
                        
                        class MyClass {
                            private final Object it = new com.acme.ExperimentalType1();
                        }
                        """));
        assertThat(messages, is(List.of()));
    }

    static List<String> compile(Processor processor, List<Path> classpath, JavaFileObject... compilationUnits) throws IOException {
        var compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<>();
        var manager = compiler.getStandardFileManager(diagnostics, null, null);
        var workDir = Files.createTempDirectory("apt-test");
        var classOutput = Files.createDirectory(workDir.resolve("classes"));
        manager.setLocationFromPaths(StandardLocation.SOURCE_PATH, List.of(classOutput));
        manager.setLocationFromPaths(StandardLocation.CLASS_PATH, classpath);
        manager.setLocationFromPaths(StandardLocation.CLASS_OUTPUT, List.of(classOutput));
        var task = compiler.getTask(null, manager, diagnostics, List.of("--release", "21"), null, List.of(compilationUnits));
        task.setProcessors(List.of(processor));
        task.call();
        var messages = new ArrayList<String>();
        for (var diagnostic : diagnostics.getDiagnostics()) {
            messages.add(diagnostic.toString());
        }
        return messages;
    }

    @SuppressWarnings("SameParameterValue")
    static List<Path> paths(Class<?>... classes) {
        try {
            List<Path> paths = new ArrayList<>();
            for (var cls : classes) {
                paths.add(Paths.get(cls.getProtectionDomain().getCodeSource().getLocation().toURI()));
            }
            return paths;
        } catch (URISyntaxException e) {
            throw new RuntimeException(e);
        }
    }

    static class JavaSourceFromString extends SimpleJavaFileObject {

        private final String code;

        JavaSourceFromString(String fileName, @Language("java") String code) {
            super(URI.create("string:///" + fileName), Kind.SOURCE);
            this.code = code;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return code;
        }
    }
}
