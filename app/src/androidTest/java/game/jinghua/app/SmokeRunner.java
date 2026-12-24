package game.jinghua.app;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import game.jinghua.core.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** Real Android instrumentation. Runs only against the isolated .smoke application. */
public final class SmokeRunner extends Instrumentation {
    private static final String TARGET="game.jinghua.app.smoke";
    private final StringBuilder report=new StringBuilder();
    private Activity activity;
    private int checks;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        super.onStart();Bundle result=new Bundle();
        try{
            require(TARGET.equals(getTargetContext().getPackageName()),"isolated test application");
            newGameSmoke();
            legacySmoke();
            closeActivity();
            result.putString("stream",report+"\nJINGHUA_SMOKE_OK checks="+checks+"\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){
            try{closeActivity();}catch(Throwable ignored){}
            result.putString("stream",report+"\nJINGHUA_SMOKE_FAILED\n"+android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
    private void require(boolean condition,String label){
        if(!condition)throw new AssertionError(label);
        checks++;report.append("PASS ").append(label).append('\n');
        android.util.Log.i("JinghuaSmoke",label);
    }
    private String session(){return UUID.randomUUID().toString().replace("-","");}
    private Path directory(String token){return getTargetContext().getFilesDir().toPath().resolve("smoke-runs").resolve(token);}
    private void launch(String token)throws Exception{
        Intent i=new Intent().setClassName(TARGET,"game.jinghua.app.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(MainActivity.SMOKE_SESSION,token);
        activity=startActivitySync(i);waitForIdleSync();
    }
    private void closeActivity()throws Exception{
        if(activity==null)return;
        Activity old=activity;main(()->{old.finish();return null;});waitForIdleSync();activity=null;
    }
    private <T>T main(Callable<T> action)throws Exception{
        AtomicReference<T> value=new AtomicReference<>();AtomicReference<Throwable> failure=new AtomicReference<>();
        runOnMainSync(()->{try{value.set(action.call());}catch(Throwable t){failure.set(t);}});
        if(failure.get()!=null)throw new AssertionError("UI thread action failed",failure.get());
        return value.get();
    }
    private static View locate(View v,String text,boolean prefix){
        if(v instanceof TextView t){
            String words=t.getText().toString();
            if(prefix?words.startsWith(text):words.equals(text))return t;
        }
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            View child=locate(g.getChildAt(i),text,prefix);if(child!=null)return child;
        }
        return null;
    }
    private boolean hasText(String text,boolean prefix)throws Exception{
        return main(()->locate(activity.getWindow().getDecorView(),text,prefix)!=null);
    }
    private void expect(String text,boolean prefix)throws Exception{
        waitForIdleSync();require(hasText(text,prefix),"visible native layout text: "+text);
    }
    private void click(String text,boolean prefix)throws Exception{
        boolean handled=main(()->{
            View item=locate(activity.getWindow().getDecorView(),text,prefix);
            if(item==null)return false;
            while(!item.isClickable()&&item.getParent() instanceof View parent)item=parent;
            return item.isEnabled()&&item.isClickable()&&item.performClick();
        });
        require(handled,"native click: "+text);waitForIdleSync();
    }
    /** Dialogs are separate windows; use the accessibility tree, never private fields. */
    private void dialogClick(String text,boolean prefix)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+12000;
        while(SystemClock.elapsedRealtime()<deadline){
            waitForIdleSync();AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
            if(root!=null){
                List<AccessibilityNodeInfo> matches=root.findAccessibilityNodeInfosByText(text);
                for(AccessibilityNodeInfo v:matches){
                    CharSequence label=v.getText();
                    if(label==null||!(prefix?label.toString().startsWith(text):label.toString().equals(text)))continue;
                    AccessibilityNodeInfo node=v;
                    while(node!=null&&!node.isClickable())node=node.getParent();
                    if(node!=null&&node.isEnabled()&&node.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
                        require(true,"dialog click: "+text);waitForIdleSync();return;
                    }
                }
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("dialog item not clickable: "+text);
    }
    private World read(SaveStore store)throws Exception{return store.load("auto");}
    private World waitDate(SaveStore store,LocalDate date)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+90000;
        while(SystemClock.elapsedRealtime()<deadline){
            if(store.exists("auto")){
                World w=read(store);
                if(w.date().isAfter(date))throw new AssertionError("advanced beyond expected checkpoint: "+w.date());
                if(w.date().equals(date)){
                    waitForIdleSync();
                    String header=w.date().format(java.time.format.DateTimeFormatter.ofPattern("yyyy年 MM月 dd日"));
                    if(hasText(header,true))return w;
                }
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("save/UI date never reached "+date);
    }
    private void newGameSmoke()throws Exception{
        String token=session();SaveStore store=new SaveStore(directory(token));
        launch(token);expect("开启新的历史",false);
        click("创建人物与世界",false);dialogClick("创建",false);
        World initial=waitDate(store,Scenario.START);
        require(initial.player().name().equals("沈明")&&initial.persons().size()==101,"new world created and saved through real UI");
        expect("个人工作台",false);
        click("生活",false);expect("人物名册",true);
        click("家庭",false);expect("家庭生活",false);
        click("财务",false);expect("个人账本",false);
        click("仕途",false);expect("干部档案",false);
        click("政治",false);expect("政治组织 · 津兰公民发展党",false);
        click("监督",false);expect("个人经济利益",false);
        click("政经",false);expect("地方治理 ·",true);
        click("经济",false);expect("宏观经济 ·",true);
        click("世界",false);expect("组织名册",true);
        click("地区",false);expect("行政区划",true);
        click("首页",false);expect("个人工作台",false);
        click("待办",true);expect("待办与关键结果",false);
        click("成长",false);expect("人生方向与成长目标",false);
        click("重要事项暂停：开启",false);
        require(!PlayGuide.settings(read(store)).pauseImportant(),"pause preference saved");
        click("自动日程 · 自由日程",false);dialogClick("工作优先",true);
        require(PlayGuide.settings(read(store)).schedule()==PlayGuide.Schedule.EARNINGS,"schedule picker saved");
        click("日志",false);expect("世界日志",true);
        click("首页",false);
        click("学习",false);World studied=waitDate(store,Scenario.START.plusDays(1));
        require(studied.profile(studied.playerId()).studyDays()==1&&studied.profile(studied.playerId()).workDays()==0,"manual action overrides automatic work schedule");
        click("手动保存",false);dialogClick("存档一",true);
        require(store.exists("slot1")&&store.load("slot1").date().equals(studied.date()),"manual slot saved through UI");
        click("7日",false);World advanced=waitDate(store,studied.date().plusDays(7));
        require(advanced.date().equals(Scenario.START.plusDays(8)),"background time advance reaches exact date and auto-save");
        closeActivity();launch(token);
        expect("个人工作台",false);
        require(read(store).date().equals(advanced.date()),"persistent world after activity restart");
        click("读取存档",false);dialogClick("存档一",true);dialogClick("读取",false);
        World restored=waitDate(store,studied.date());
        require(Arrays.equals(SaveStore.encode(restored),SaveStore.encode(studied)),"manual restore rolls back to same saved state");
        closeActivity();
    }
    private void legacySmoke()throws Exception{
        String token=session();Path dir=directory(token);Files.createDirectories(dir);
        SaveStore store=new SaveStore(dir);
        try(InputStream fixture=getContext().getAssets().open("v10-legacy.jhw")){
            Files.copy(fixture,store.slotPath("auto"));
        }
        World before=read(store);
        require(before.player().name().equals("林澄"),"byte-for-byte original V10 fixture in isolated session");
        launch(token);expect("个人工作台",false);
        click("1日",false);World migrated=waitDate(store,before.date().plusDays(1));
        byte[] bytes=Files.readAllBytes(store.slotPath("auto"));
        require(ByteBuffer.wrap(bytes).getInt(4)==World.SCHEMA&&migrated.playerId()==before.playerId()&&
            PlayGuide.settings(migrated).path()==PlayGuide.Path.WEALTH,"legacy migration saved in current format from Android UI");
        closeActivity();
    }
}
