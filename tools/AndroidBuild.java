import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import java.util.zip.*;
import javax.tools.ToolProvider;

/**
 * Cross-platform, fail-closed Android build and verification launcher.
 * Uses only locally configured official SDK/Gradle tools; never fabricates an APK.
 */
public class AndroidBuild {
    private static final boolean WINDOWS=System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
    private static final String VERSION="0.12.1", CODE="13", PACKAGE="game.jinghua.app";
    private static final String APK_NAME="Jinghua-"+VERSION+"-preview.apk";
    private static final Pattern MIN_SDK = Pattern.compile("(?m)^(?:minSdkVersion|sdkVersion):'26'\\r?$");
    private static final Path ROOT=Path.of("").toAbsolutePath().normalize();
    private static Path sdkForProcesses;
    private record Config(Path sdk,Path gradle,Path aapt2,Path signer,Path adb,List<String> errors){}
    private record Structure(int entries,int dex,long bytes){}
    public static void main(String[] args)throws Exception{
        Set<String> flags=new HashSet<>(Arrays.asList(args));
        if(!Set.of("--check","--with-smoke","--device","--device-only","--self-test").containsAll(flags)){
            System.err.println("Usage: build-apk [--check | --self-test | --with-smoke | --device | --device-only]");System.exit(2);
        }
        if(flags.contains("--self-test")){selfTest();return;}
        boolean deviceOnly=flags.contains("--device-only");
        Config c=preflight(deviceOnly);
        if(!c.errors().isEmpty()){
            for(String error:c.errors())System.err.println("MISSING: "+error);
            System.err.println(deviceOnly ? "NOT TESTED: 请配置 JDK 17 和 Android platform-tools。"
                : "NOT BUILT: 请配置 Android SDK 35 / Build Tools 35.0.0、JDK 17、Gradle 8.9。");
            System.exit(2);
        }
        if(flags.contains("--check")){System.out.println("PREFLIGHT_OK (工具存在，尚未构建)");return;}
        sdkForProcesses=c.sdk();
        Path dist=ROOT.resolve("dist");
        Path output=dist.resolve(APK_NAME);
        Path smokeDir=dist.resolve("smoke");
        if(deviceOnly){
            deviceSmoke(c,smokeDir.resolve("app-smoke.apk"),smokeDir.resolve("app-smoke-androidTest.apk"),dist);
            return;
        }
        boolean smoke=flags.contains("--with-smoke")||flags.contains("--device");
        String gradleVersion=capture(command(c.gradle(),"--version"),60);
        if(!Pattern.compile("(?m)^Gradle 8\\.9\\s*$").matcher(gradleVersion).find())
            throw new IOException("需要固定 Gradle 8.9，实际输出：\n"+gradleVersion);
        List<String> tasks=new ArrayList<>(List.of(":app:assembleDebug"));
        if(smoke)tasks.addAll(List.of(":app:assembleSmoke",":app:assembleSmokeAndroidTest"));
        tasks.add("--no-daemon");
        run(command(c.gradle(),tasks.toArray(String[]::new)));
        Path debug=ROOT.resolve("app/build/outputs/apk/debug/app-debug.apk");
        audit(debug,c,PACKAGE,CODE,VERSION,true);
        Path smokeApk=ROOT.resolve("app/build/outputs/apk/smoke/app-smoke.apk");
        Path testApk=ROOT.resolve("app/build/outputs/apk/androidTest/smoke/app-smoke-androidTest.apk");
        if(smoke){
            audit(smokeApk,c,PACKAGE+".smoke",CODE,VERSION+"-smoke",true);
            audit(testApk,c,PACKAGE+".smoke.test",null,null,false);
        }
        Files.createDirectories(dist);
        Files.copy(debug,output,StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(dist.resolve("SHA256SUMS.txt"),sha256(output)+"  "+output.getFileName()+"\n");
        if(smoke){
            Files.createDirectories(smokeDir);
            Files.copy(smokeApk,smokeDir.resolve(smokeApk.getFileName()),StandardCopyOption.REPLACE_EXISTING);
            Files.copy(testApk,smokeDir.resolve(testApk.getFileName()),StandardCopyOption.REPLACE_EXISTING);
        }
        System.out.println("APK_BUILT_AND_VERIFIED: "+output);
        if(flags.contains("--device"))deviceSmoke(c,smokeApk,testApk,dist);
    }
    private static Config preflight(boolean deviceOnly)throws IOException{
        List<String> errors=new ArrayList<>();
        if(Runtime.version().feature()<17||ToolProvider.getSystemJavaCompiler()==null)errors.add("JDK 17+ including compiler");
        if(!Files.isRegularFile(ROOT.resolve("settings.gradle")))errors.add("run from the JinghuaWorld project root");
        Path sdk=null;
        Path props=ROOT.resolve("local.properties");
        if(Files.isRegularFile(props)){
            Properties p=new Properties();try(Reader r=Files.newBufferedReader(props)){p.load(r);}
            String value=p.getProperty("sdk.dir");if(value!=null&&!value.isBlank())sdk=Path.of(value);
        }
        if(sdk==null)for(String key:List.of("ANDROID_HOME","ANDROID_SDK_ROOT")){
            String value=System.getenv(key);
            if(value!=null&&!value.isBlank()){sdk=Path.of(value);break;}
        }
        if(sdk==null){
            List<Path> candidates=new ArrayList<>();String home=System.getProperty("user.home");
            candidates.add(Path.of(home,"Android","Sdk"));candidates.add(Path.of(home,"Library","Android","sdk"));
            String local=System.getenv("LOCALAPPDATA");if(local!=null)candidates.add(Path.of(local,"Android","Sdk"));
            for(Path p:candidates)if(Files.isDirectory(p)){sdk=p;break;}
        }
        Path aapt=null,signer=null,adb=null;
        if(sdk==null)errors.add("ANDROID_HOME / ANDROID_SDK_ROOT / local.properties sdk.dir");
        else{
            sdk=sdk.toAbsolutePath().normalize();Path bt=sdk.resolve("build-tools/35.0.0");
            if(!deviceOnly&&!Files.isRegularFile(sdk.resolve("platforms/android-35/android.jar")))errors.add("SDK platform android-35");
            aapt=bt.resolve(WINDOWS?"aapt2.exe":"aapt2");signer=bt.resolve(WINDOWS?"apksigner.bat":"apksigner");
            adb=sdk.resolve("platform-tools").resolve(WINDOWS?"adb.exe":"adb");
            if(!deviceOnly&&!Files.isRegularFile(aapt))errors.add("Build Tools 35.0.0 aapt2");
            if(!deviceOnly&&!Files.isRegularFile(signer))errors.add("Build Tools 35.0.0 apksigner");
            if(deviceOnly&&!Files.isRegularFile(adb))errors.add("platform-tools adb");
        }
        Path wrapper=ROOT.resolve(WINDOWS?"gradlew.bat":"gradlew");Path gradle=Files.isRegularFile(wrapper)?wrapper:which(WINDOWS?"gradle.bat":"gradle");
        if(!deviceOnly&&gradle==null)errors.add("Gradle 8.9 on PATH (or project wrapper)");
        System.out.println("Java: "+Runtime.version()+"\nSDK: "+sdk+"\nGradle: "+gradle);
        return new Config(sdk,gradle,aapt,signer,adb,List.copyOf(errors));
    }
    private static Path which(String name){
        for(String part:System.getenv().getOrDefault("PATH","").split(Pattern.quote(File.pathSeparator))){
            if(part.isBlank())continue;Path p=Path.of(part).resolve(name);
            if(Files.isRegularFile(p)&&(WINDOWS||Files.isExecutable(p)))return p.toAbsolutePath();
        }
        return null;
    }
    private static List<String> command(Path executable,String... args){
        ArrayList<String> command=new ArrayList<>();
        if(WINDOWS&&executable.toString().toLowerCase(Locale.ROOT).endsWith(".bat")){
            // PowerShell invocation preserves spaces and non-ASCII paths in batch arguments.
            StringBuilder script=new StringBuilder("& ").append(psLiteral(executable.toString()));
            for(String arg:args)script.append(' ').append(psLiteral(arg));
            script.append("; if ($null -eq $LASTEXITCODE) { exit 1 }; exit $LASTEXITCODE");
            return List.of("powershell.exe","-NoLogo","-NoProfile","-NonInteractive","-Command",script.toString());
        }
        command.add(executable.toString());command.addAll(Arrays.asList(args));
        return command;
    }
    private static String psLiteral(String value){return "'"+value.replace("'","''")+"'";}
    private static ProcessBuilder process(List<String> command){
        ProcessBuilder b=new ProcessBuilder(command).directory(ROOT.toFile());
        if(sdkForProcesses!=null){b.environment().put("ANDROID_HOME",sdkForProcesses.toString());b.environment().put("ANDROID_SDK_ROOT",sdkForProcesses.toString());}
        return b;
    }
    private static void run(List<String> command)throws Exception{
        Process p=process(command).inheritIO().start();int code=p.waitFor();
        if(code!=0)throw new IOException("Command failed ("+code+"): "+command);
    }
    private static String capture(List<String> command,int seconds)throws Exception{
        Process p=process(command).redirectErrorStream(true).start();
        ExecutorService pool=Executors.newSingleThreadExecutor();
        try{
            Future<byte[]> read=pool.submit(()->{try(InputStream in=p.getInputStream()){return in.readAllBytes();}});
            if(!p.waitFor(seconds,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("Command timed out: "+command);}
            String output=new String(read.get(10,TimeUnit.SECONDS),java.nio.charset.StandardCharsets.UTF_8);
            if(p.exitValue()!=0)throw new IOException("Command failed ("+p.exitValue()+"): "+command+"\n"+output);
            return output;
        }finally{pool.shutdownNow();if(p.isAlive())p.destroyForcibly();}
    }
    private static Structure inspectStructure(Path apk,boolean requireResources)throws Exception{
        if(!Files.isRegularFile(apk)||Files.size(apk)==0)throw new IOException("APK missing or empty: "+apk);
        int dex=0,entries=0;boolean manifest=false,resources=false;Set<String> names=new HashSet<>();
        try(ZipFile z=new ZipFile(apk.toFile())){
            Enumeration<? extends ZipEntry> all=z.entries();byte[] buffer=new byte[65536];
            while(all.hasMoreElements()){
                ZipEntry entry=all.nextElement();String name=entry.getName();entries++;
                if(!names.add(name)||name.startsWith("/")||name.contains("\\")||Arrays.asList(name.split("/")).contains(".."))
                    throw new IOException("Unsafe/duplicate ZIP entry: "+name);
                if(entry.isDirectory())continue;
                CRC32 crc=new CRC32();long count=0;byte[] first=new byte[8];int got=0;
                try(InputStream in=z.getInputStream(entry)){
                    for(int n;(n=in.read(buffer))!=-1;){
                        int take=Math.min(n,first.length-got);if(take>0){System.arraycopy(buffer,0,first,got,take);got+=take;}
                        crc.update(buffer,0,n);count+=n;
                    }
                }
                if(count!=entry.getSize()||crc.getValue()!=entry.getCrc())throw new IOException("ZIP CRC/length mismatch: "+name);
                if(name.equals("AndroidManifest.xml")){
                    manifest=got>=4&&first[0]==3&&first[1]==0&&first[2]==8&&first[3]==0;
                }
                if(name.equals("resources.arsc"))resources=count>0;
                if(name.matches("classes([2-9]|[1-9][0-9]+)?\\.dex")){
                    boolean magic=got==8&&first[0]=='d'&&first[1]=='e'&&first[2]=='x'&&first[3]=='\n'&&first[7]==0;
                    for(int i=4;i<=6;i++)magic&=first[i]>='0'&&first[i]<='9';
                    if(!magic||count<112)throw new IOException("Invalid DEX magic/header: "+name);
                    dex++;
                }
            }
        }
        if(!manifest||!names.contains("classes.dex")||dex<1||requireResources&&!resources)
            throw new IOException("Missing binary manifest, primary DEX or compiled resources: "+apk);
        return new Structure(entries,dex,Files.size(apk));
    }
    private static void audit(Path apk,Config c,String pkg,String versionCode,String versionName,boolean launcher)throws Exception{
        Structure s=inspectStructure(apk,launcher);
        String badging=capture(command(c.aapt2(),"dump","badging",apk.toString()),60);
        if(!badging.contains("package: name='"+pkg+"'"))throw new IOException("Wrong package: "+badging);
        if(versionCode!=null&&!badging.contains("versionCode='"+versionCode+"'"))throw new IOException("Wrong versionCode: "+badging);
        if(versionName!=null&&!badging.contains("versionName='"+versionName+"'"))throw new IOException("Wrong versionName: "+badging);
        if(launcher&&(!MIN_SDK.matcher(badging).find()||!badging.contains("targetSdkVersion:'35'")||
            !badging.contains("launchable-activity: name='game.jinghua.app.MainActivity'")))
            throw new IOException("Wrong SDK or launcher declaration: "+badging);
        String signature=capture(command(c.signer(),"verify","--verbose","--print-certs",apk.toString()),60);
        System.out.println("APK audit passed: "+apk+" "+s+"\nSHA-256 "+sha256(apk)+"\n"+signature);
    }
    private static String sha256(Path path)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[65536];
        try(InputStream in=Files.newInputStream(path)){for(int n;(n=in.read(buffer))!=-1;)md.update(buffer,0,n);}
        return HexFormat.of().formatHex(md.digest());
    }
    private static void deviceSmoke(Config c,Path smoke,Path tests,Path dist)throws Exception{
        if(c.adb()==null||!Files.isRegularFile(c.adb()))throw new IOException("Platform-tools adb missing; APK built, device validation not run");
        String devices=capture(command(c.adb(),"devices"),30);List<String> online=new ArrayList<>();
        for(String line:devices.split("\\R"))if(line.endsWith("\tdevice"))online.add(line.substring(0,line.indexOf('\t')));
        String serial=System.getenv("ANDROID_SERIAL");
        if(serial==null||serial.isBlank()){
            if(online.size()!=1)throw new IOException("需要唯一已授权的设备或明确设置 ANDROID_SERIAL：\n"+devices);
            serial=online.get(0);
        }
        if(!online.contains(serial))throw new IOException("指定设备未授权或离线："+serial);
        // No installs or data clearing on the real game package. Only isolated smoke/test IDs.
        run(command(c.adb(),"-s",serial,"install","-r","-t",smoke.toString()));
        run(command(c.adb(),"-s",serial,"install","-r","-t",tests.toString()));
        String result=capture(command(c.adb(),"-s",serial,"shell","am","instrument","-w","-r",PACKAGE+".smoke.test/game.jinghua.app.SmokeRunner"),600);
        Files.writeString(dist.resolve("ANDROID-SMOKE-RESULT.txt"),result);
        System.out.println(result);
        if(!result.contains("JINGHUA_SMOKE_OK checks=")||result.contains("JINGHUA_SMOKE_FAILED")||!result.contains("INSTRUMENTATION_CODE: -1"))
            throw new IOException("Device smoke validation failed; see dist/ANDROID-SMOKE-RESULT.txt");
        System.out.println("DEVICE_SMOKE_PASSED");
    }
    private static void selfTest()throws Exception{
        Path dir=Files.createTempDirectory("jinghua-apk-audit-");
        try{
            Path structural=dir.resolve("structure-fixture.zip"),missing=dir.resolve("missing-dex.zip"),bad=dir.resolve("bad-dex.zip");
            fixture(structural,true,true);fixture(missing,false,true);fixture(bad,true,false);
            if(inspectStructure(structural,true).dex()!=1)throw new AssertionError("structure check");
            for(Path p:List.of(missing,bad)){
                boolean rejected=false;try{inspectStructure(p,true);}catch(IOException expected){rejected=true;}
                if(!rejected)throw new AssertionError("invalid fixture accepted "+p);
            }
            Path wrongManifest=dir.resolve("wrong-manifest.zip");
            try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(wrongManifest))){
                add(z,"AndroidManifest.xml","<manifest/>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                add(z,"resources.arsc",new byte[]{1});
                byte[] dex=new byte[112];System.arraycopy(new byte[]{'d','e','x','\n','0','3','5',0},0,dex,0,8);add(z,"classes.dex",dex);
            }
            boolean rejectedManifest=false;try{inspectStructure(wrongManifest,true);}catch(IOException expected){rejectedManifest=true;}
            if(!rejectedManifest||!psLiteral("it's a path").equals("'it''s a path'"))throw new AssertionError("manifest/quoting check");
            for(String good:List.of("\nsdkVersion:'26'\n","\r\nminSdkVersion:'26'\r\n")){
                if(!MIN_SDK.matcher(good).find())throw new AssertionError("minimum SDK label: "+good);
            }
            if(MIN_SDK.matcher("targetSdkVersion:'26'\nminSdkVersion:'27'\n").find())
                throw new AssertionError("minimum SDK audit accepted the wrong API");
            System.out.println("APK_STRUCTURE_AUDIT_SELFTEST_OK (synthetic ZIP fixtures only; no APK or signature created)");
        }finally{
            try(var files=Files.list(dir)){for(Path p:files.toList())Files.deleteIfExists(p);}
            Files.deleteIfExists(dir);
        }
    }
    private static void fixture(Path path,boolean dex,boolean valid)throws IOException{
        try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(path))){
            add(zip,"AndroidManifest.xml",new byte[]{3,0,8,0,0,0,0,0});
            add(zip,"resources.arsc",new byte[]{1,2,3});
            if(dex){byte[] bytes=new byte[112];if(valid)System.arraycopy(new byte[]{'d','e','x','\n','0','3','5',0},0,bytes,0,8);add(zip,"classes.dex",bytes);}
        }
    }
    private static void add(ZipOutputStream zip,String name,byte[] bytes)throws IOException{zip.putNextEntry(new ZipEntry(name));zip.write(bytes);zip.closeEntry();}
}
