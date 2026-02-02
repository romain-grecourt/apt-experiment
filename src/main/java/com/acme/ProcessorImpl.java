package com.acme;

import java.lang.annotation.Annotation;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;

class ProcessorImpl extends AbstractProcessor {
    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        var trees = Trees.instance(processingEnv);
        var messager = processingEnv.getMessager();
        for (var rootElement : roundEnv.getRootElements()) {
            var path = trees.getPath(rootElement);
            if (path != null) {
                var unit = path.getCompilationUnit();
                var scanner = new TreeScannerImpl(trees, unit);
                scanner.scan(unit, null);
                for (var entry : scanner.refs.entrySet()) {
                    for (var ref : entry.getValue()) {
                        messager.printWarning(
                                "%s is marked as %s"
                                        .formatted(ref.name, ref.annot.getSimpleName().toUpperCase()), entry.getKey());
                    }
                }
            }
        }
        return false;
    }

    @Override
    public Set<String> getSupportedAnnotationTypes() {
        return Set.of("*");
    }

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.RELEASE_21;
    }

    record Ref(Class<? extends Annotation> annot, String name) {
    }

    private static class TreeScannerImpl extends TreeScanner<Void, Void> {

        private final Trees trees;
        private final CompilationUnitTree unit;
        private final Map<Element, Set<Ref>> refs = new HashMap<>();

        TreeScannerImpl(Trees trees, CompilationUnitTree unit) {
            this.trees = trees;
            this.unit = unit;
        }

        @Override
        public Void visitMemberSelect(MemberSelectTree node, Void unused) {
            var path = trees.getPath(unit, node);
            if (path != null) {
                var elt = trees.getElement(path);
                if (elt instanceof TypeElement typeElement) {
                    var annot = typeElement.getAnnotation(Experimental.class);
                    if (annot != null) {
                        var enclosingElt = enclosingElement(path);
                        if (enclosingElt != null && !isSuppressed(enclosingElt)) {
                            var ref = new Ref(Experimental.class, typeElement.toString());
                            refs.computeIfAbsent(enclosingElt, k -> new HashSet<>()).add(ref);
                        }
                        return null;
                    }
                }
            }
            return super.visitMemberSelect(node, unused);
        }

        boolean isSuppressed(Element element) {
            var e = element;
            while (e != null) {
                var annot = e.getAnnotation(SuppressWarnings.class);
                if (annot != null) {
                    for (var s : annot.value()) {
                        if ("helidon:api".equals(s)) {
                            return true;
                        }
                    }

                }
                e = e.getEnclosingElement();
            }
            return false;
        }

        Element enclosingElement(TreePath node) {
            var n = node;
            while (n != null) {
                switch (n.getLeaf().getKind()) {
                    case VARIABLE -> {
                        var elt = trees.getElement(n);
                        if (elt != null && elt.getKind() == ElementKind.FIELD) {
                            return elt;
                        }
                    }
                    case METHOD, CLASS -> {
                        return trees.getElement(n);
                    }
                    default -> {
                        // no-op
                    }
                }
                n = n.getParentPath();
            }
            return trees.getElement(node);
        }
    }
}
