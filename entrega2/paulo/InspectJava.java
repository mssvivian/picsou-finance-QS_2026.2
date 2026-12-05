package entrega2;

import com.sun.source.tree.*;
import com.sun.source.util.*;
import javax.tools.*;
import java.nio.file.*;
import java.util.*;

/** Small, explicit AST inspection tool. Not SonarQube, PMD or a security audit. */
public final class InspectJava {
    public static void main(String[] args) throws Exception {
        var compiler=ToolProvider.getSystemJavaCompiler();
        try(var manager=compiler.getStandardFileManager(null,null,java.nio.charset.StandardCharsets.UTF_8)) {
            var diagnostics=new DiagnosticCollector<JavaFileObject>();
            var files=manager.getJavaFileObjectsFromStrings(Arrays.asList(args).subList(1,args.length));
            var task=(JavacTask)compiler.getTask(null,manager,diagnostics,List.of("-proc:none"),null,files);
            var findings=new ArrayList<String>();var trees=Trees.instance(task);
            for(var unit:task.parse()) {
                String file=Path.of(unit.getSourceFile().toUri()).toString();
                new TreeScanner<Void,Void>() {
                    private void report(Tree t,String rule,String message) {
                        long line=unit.getLineMap().getLineNumber(trees.getSourcePositions().getStartPosition(unit,t));
                        findings.add(file+"\t"+line+"\t"+rule+"\t"+message);
                    }
                    @Override public Void visitImport(ImportTree t,Void p) {
                        if(t.getQualifiedIdentifier().toString().endsWith(".*")) report(t,"QS001","Wildcard import obscures dependencies");
                        return super.visitImport(t,p);
                    }
                    @Override public Void visitMethodInvocation(MethodInvocationTree t,Void p) {
                        if(t.getArguments().isEmpty() && t.getMethodSelect() instanceof MemberSelectTree s
                            && Set.of("toLowerCase","toUpperCase").contains(s.getIdentifier().toString()))
                            report(t,"QS002","Case conversion depends on the host default Locale");
                        return super.visitMethodInvocation(t,p);
                    }
                    @Override public Void visitMethod(MethodTree method,Void p) {
                        var locals=new ArrayList<VariableTree>();var reads=new HashSet<String>();
                        if(method.getBody()!=null) new TreeScanner<Void,Void>() {
                            @Override public Void visitLambdaExpression(LambdaExpressionTree t,Void v) {
                                // A functional interface fixes its arity; an intentionally unused parameter is not a dead local.
                                scan(t.getBody(),v);return null;
                            }
                            @Override public Void visitVariable(VariableTree t,Void v) {
                                locals.add(t);return super.visitVariable(t,v);
                            }
                            @Override public Void visitIdentifier(IdentifierTree t,Void v) {
                                reads.add(t.getName().toString());return null;
                            }
                            @Override public Void visitAssignment(AssignmentTree t,Void v) {
                                scan(t.getExpression(),v);return null; // writes do not prove a variable is read
                            }
                        }.scan(method.getBody(),null);
                        for(var local:locals) if(!reads.contains(local.getName().toString()))
                            report(local,"QS003","Local variable is never read: "+local.getName());
                        return super.visitMethod(method,p);
                    }
                }.scan(unit,null);
            }
            if(diagnostics.getDiagnostics().stream().anyMatch(d->d.getKind()==Diagnostic.Kind.ERROR))
                throw new IllegalStateException("Parsing failed: "+diagnostics.getDiagnostics());
            Files.write(Path.of(args[0]),findings);
            System.out.println("INSPECTION files="+(args.length-1)+" findings="+findings.size());
        }
    }
}
