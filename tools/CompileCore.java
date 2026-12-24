import java.nio.file.*;
import java.util.*;
import javax.tools.*;
public class CompileCore {
    public static void main(String[] args)throws Exception {
        JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
        if(compiler==null)throw new IllegalStateException("需要 Java JDK 或 jdk.compiler 模块");
        List<String> flags=new ArrayList<>(List.of("-source","17","-target","17","-encoding","UTF-8","-d",args[0]));
        try(var paths=Files.walk(Path.of("core/src"))){paths.filter(p->p.toString().endsWith(".java")).forEach(p->flags.add(p.toString()));}
        System.exit(compiler.run(null,System.out,System.err,flags.toArray(new String[0])));
    }
}
