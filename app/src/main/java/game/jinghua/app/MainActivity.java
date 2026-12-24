package game.jinghua.app;

import android.app.*;
import android.content.DialogInterface;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import game.jinghua.core.*;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.*;
import game.jinghua.core.World.Person;
import static game.jinghua.core.World.*;
import static game.jinghua.core.PersonLife.*;

/** Native view shell for Modules 01–12; all world rules live in :core. */
public final class MainActivity extends Activity {
    private static final int INK=Color.rgb(24,45,49), TEAL=Color.rgb(38,102,92), PAPER=Color.rgb(244,242,236), MUTED=Color.rgb(91,108,107);
    private final String[] tabs={"总览","人物","财务","人事","经济","治理","政治","监督","家庭","机构","地区","日志","待办","成长"};
    private final String[] groupNames={"首页","生活","仕途","政经","世界"};
    private final int[][] groups={{0,12,13,11},{1,8,2},{3,6,7},{5,4},{9,10}};
    private SaveStore.Advance activeAdvance;
    private boolean busy=false;
    private final String[] slots={"auto","slot1","slot2","slot3"};
    private final String[] slotNames={"自动存档","存档一","存档二","存档三"};
    private World world;
    private SaveStore saves;
    private int selected=0;
    private boolean allVacancies=false;
    private long economyRegion=0, governanceRegion=0, politicsRegion=0;
    private LinearLayout root, content;
    private final DateTimeFormatter dateFmt=DateTimeFormatter.ofPattern("yyyy年 MM月 dd日");
    static final String SMOKE_SESSION="game.jinghua.app.SMOKE_SESSION";
    private java.nio.file.Path saveDirectory(){
        java.nio.file.Path base=getFilesDir().toPath();
        // Only the separately installed smoke build can select a test session.
        if(getPackageName().equals("game.jinghua.app.smoke")){
            String token=getIntent().getStringExtra(SMOKE_SESSION);
            if(token!=null&&token.matches("[a-f0-9]{32}"))return base.resolve("smoke-runs").resolve(token);
        }
        return base.resolve("worlds");
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        saves=new SaveStore(saveDirectory());
        try{world=saves.openAuto();}
        catch(IOException ex){notice("自动存档不可读","原文件未被覆盖。你可尝试读取其他存档。");}
        if(world!=null&&state!=null){
            selected=Math.max(0,Math.min(tabs.length-1,state.getInt("selected")));
            economyRegion=state.getLong("economyRegion");governanceRegion=state.getLong("governanceRegion");politicsRegion=state.getLong("politicsRegion");
            if(!world.regions().containsKey(economyRegion))economyRegion=0;
            if(!world.regions().containsKey(governanceRegion))governanceRegion=0;
            if(!world.regions().containsKey(politicsRegion))politicsRegion=0;
        }
        render();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        state.putInt("selected",selected);state.putLong("economyRegion",economyRegion);state.putLong("governanceRegion",governanceRegion);state.putLong("politicsRegion",politicsRegion);super.onSaveInstanceState(state);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration){
        super.onConfigurationChanged(configuration);if(!busy)render();
    }
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
    private TextView label(String s,float size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout line(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private void add(LinearLayout target,View v,int bottom){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(bottom);target.addView(v,p);}
    private Button button(String s,Runnable action,boolean primary){
        Button b=new Button(this);b.setText(s);b.setTextSize(14);b.setTextColor(primary?Color.WHITE:INK);b.setAllCaps(false);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setBackground(bg(primary?TEAL:Color.rgb(226,232,225),8));b.setOnClickListener(v->action.run());return b;
    }
    private void equal(LinearLayout row,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(2),0,dp(2),0);row.addView(v,p);}
    private void notice(String title,String message){new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("确定",null).show();}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void render(){
        root=column();root.setBackgroundColor(PAPER);
        root.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        setContentView(root);
        if(android.os.Build.VERSION.SDK_INT>=35){
            root.post(()->{
                WindowInsetsController bars=getWindow().getInsetsController();
                if(bars!=null)bars.setSystemBarsAppearance(WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
            });
        }
        boolean compact=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout head=column();head.setBackgroundColor(INK);head.setPadding(dp(18),dp(compact?5:15),dp(18),dp(compact?5:14));
        add(head,label("景华纪事",compact?18:25,Color.WHITE,true),compact?0:4);
        add(head,label(world==null?"津兰共和国 · V0.12.1":world.date().format(dateFmt)+"  /  "+world.player().name(),14,Color.rgb(190,218,207),false),0);
        root.addView(head);
        if(world!=null){
            LinearLayout bar=line();bar.setPadding(dp(10),dp(8),dp(10),dp(8));
            equal(bar,button("1日",()->advance(1),true));equal(bar,button("7日",()->advance(7),true));equal(bar,button("推进…",()->advanceDialog(),true));root.addView(bar);
            int active=0;for(int g=0;g<groups.length;g++)for(int idx:groups[g])if(idx==selected)active=g;
            LinearLayout nav=compact?line():column();
            LinearLayout mainNav=line();mainNav.setPadding(dp(8),0,dp(8),dp(5));
            int nameWidth=navWidth(groups.length,compact?2:1);
            for(int g=0;g<groups.length;g++){final int group=g;navItem(mainNav,navButton(groupNames[g],()->{selected=groups[group][0];render();},g==active),nameWidth);}
            HorizontalScrollView mainStrip=navStrip(mainNav,active,nameWidth);
            LinearLayout subNav=line();subNav.setPadding(dp(8),0,dp(8),dp(5));
            int subWidth=navWidth(groups[active].length,compact?2:1),index=0,subIndex=0;
            for(int idx:groups[active]){
                String name=tabs[idx];if(idx==12){int n=PlayGuide.notices(world).size();if(n>0)name+=" "+n;}
                if(idx==selected)subIndex=index;index++;
                navItem(subNav,navButton(name,()->{selected=idx;render();},selected==idx),subWidth);
            }
            HorizontalScrollView subStrip=navStrip(subNav,subIndex,subWidth);
            if(compact){nav.addView(mainStrip,new LinearLayout.LayoutParams(0,-2,1));nav.addView(subStrip,new LinearLayout.LayoutParams(0,-2,1));}
            else{nav.addView(mainStrip);nav.addView(subStrip);}
            root.addView(nav);
        }
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        content=column();content.setPadding(dp(16),dp(10),dp(16),dp(20));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(world==null){
            heading("开启新的历史");card("架空现代国家","你将以具体人物生活在津兰共和国。创建人物、选择日常行动，见证一个自主运行的社会。",null);
            add(content,button("创建人物与世界",()->newWorldDialog(),true),10);
            add(content,button("读取已有存档",()->slotDialog(false),false),0);return;
        }
        switch(selected){case 0->overview();case 1->people();case 2->finances();case 3->personnel();case 4->economy();case 5->governance();case 6->politics();case 7->integrity();case 8->family();case 9->organizations();case 10->regions();case 11->logs();case 12->todos();case 13->growth();}
    }
    private int navWidth(int items,int columns){
        int width=getResources().getDisplayMetrics().widthPixels/columns-dp(16);
        float scale=Math.max(1f,getResources().getConfiguration().fontScale);
        return Math.max(dp(62*scale),width/items);
    }
    private void navItem(LinearLayout row,View view,int width){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(Math.max(dp(48),width-dp(4)),-2);p.setMargins(dp(2),0,dp(2),0);row.addView(view,p);
    }
    private HorizontalScrollView navStrip(LinearLayout row,int selectedIndex,int itemWidth){
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setFillViewport(true);
        scroll.addView(row);
        scroll.post(()->{int left=dp(8)+selectedIndex*itemWidth;int right=left+itemWidth;if(right>scroll.getWidth())scroll.scrollTo(right-scroll.getWidth()+dp(8),0);});
        return scroll;
    }
    private Button navButton(String name,Runnable action,boolean active){
        Button b=button(name,action,active);b.setPadding(dp(2),0,dp(2),0);b.setMinWidth(0);b.setMinimumWidth(0);b.setSingleLine(true);return b;
    }
    private void go(PlayGuide.Page page){
        selected=page.ordinal();
        if(page==PlayGuide.Page.GOVERNANCE)governanceRegion=Governance.jurisdiction(world,world.playerId());
        if(page==PlayGuide.Page.POLITICS)politicsRegion=0;
        render();
    }
    private void guideSettings(PlayGuide.Path path,boolean tutorial,boolean pause){
        PlayGuide.configure(world,path,tutorial,pause);autoSave();render();
    }
    private void choosePath(){
        PlayGuide.Path[] paths=PlayGuide.Path.values();String[] names=Arrays.stream(paths).map(p->p.label).toArray(String[]::new);
        var settings=PlayGuide.settings(world);
        new AlertDialog.Builder(this).setTitle("选择人生方向（可随时更换）").setSingleChoiceItems(names,settings.path().ordinal(),(d,i)->{d.dismiss();guideSettings(paths[i],settings.tutorialVisible(),settings.pauseImportant());}).setNegativeButton("取消",null).show();
    }
    private void goalCard(PlayGuide.Goal g){
        card((g.achieved()?"已达成 · ":"进行中 · ")+g.title(),g.detail()+"\n当前达成度 "+g.percent()+"%",()->go(g.page()));
    }
    private String priority(PlayGuide.Priority level){
        return switch(level){case URGENT->"优先处理";case ACTION->"可办理";case WAITING->"等待结果";};
    }
    private void taskCard(PlayGuide.Notice task){
        card(priority(task.priority())+" · "+task.title(),task.detail()+(task.due()==null?"":"\n相关日期 "+task.due()),()->go(task.page()));
    }
    private void dashboard(){
        var tasks=PlayGuide.notices(world);var goal=PlayGuide.goals(world);var settings=PlayGuide.settings(world);
        long urgent=tasks.stream().filter(t->t.priority()==PlayGuide.Priority.URGENT).count();
        long complete=goal.stream().filter(PlayGuide.Goal::achieved).count();
        heading("个人工作台");
        card("待办 "+tasks.size()+" 项 · 优先处理 "+urgent+" 项",tasks.isEmpty()?"暂无待办，可自主安排生活或推进时间。":tasks.get(0).title()+"\n点击查看全部待办和重要结果",()->{selected=12;render();});
        card("成长方向 · "+settings.path().label,"阶段目标 "+complete+"/"+goal.size()+" 已达成 · 自由选择，不限制其他玩法",()->{selected=13;render();});
        if(settings.tutorialVisible()){
            var lessons=PlayGuide.tutorial(world);long done=lessons.stream().filter(PlayGuide.Goal::achieved).count();
            String next=lessons.stream().filter(g->!g.achieved()).findFirst().map(PlayGuide.Goal::detail).orElse("入门体验已完成，可自由发展。");
            card("新手指引 "+done+"/"+lessons.size(),next,()->{selected=13;render();});
        }
        var important=PlayGuide.recentImportant(world,1);
        if(!important.isEmpty())card("最近重要结果 · "+important.get(0).date(),important.get(0).text(),()->{selected=12;render();});
    }
    private void todos(){
        heading("待办与关键结果");var tasks=PlayGuide.notices(world);
        card("说明","待办由真实世界状态生成，点击进入相关系统。等待类事项由时间推进处理；自动暂停只关注新出现的优先事项及重要结果。",null);
        if(tasks.isEmpty())card("暂无待办","可以继续工作、学习或生活。",null);
        for(var t:tasks)taskCard(t);
        heading("最近重要结果");
        var events=PlayGuide.recentImportant(world,30);
        if(events.isEmpty())card("暂无重要结果","任用、招聘、家庭成长和重要治理决定将在此汇总。",null);
        for(var e:events)card(e.date()+" · "+eventKind(e.kind()),e.text(),null);
    }
    private void growth(){
        heading("人生方向与成长目标");var s=PlayGuide.settings(world);
        card(s.path().label,"目标根据实际技能、资产、经历和状态计算，不额外发放虚构奖励；可随时切换。",this::choosePath);
        for(var g:PlayGuide.goals(world))goalCard(g);
        heading("新手入门");
        if(s.tutorialVisible())for(var g:PlayGuide.tutorial(world))goalCard(g);
        add(content,button(s.tutorialVisible()?"隐藏入门指南":"显示入门指南",()->guideSettings(s.path(),!s.tutorialVisible(),s.pauseImportant()),false),8);
        heading("时间设置");
        card("自动日程 · "+s.schedule().label,s.schedule().detail+"。只影响自动日程，不替你报名、交易或决定婚姻。",this::chooseSchedule);
        add(content,button("重要事项暂停："+(s.pauseImportant()?"开启":"关闭"),()->guideSettings(s.path(),s.tutorialVisible(),!s.pauseImportant()),true),8);
        card("推进规则","自动推进在已完成的一日边界暂停，可以处理待办后继续。关闭提醒暂停也可手动中止；不会跳过 NPC、结算或到期事件。",null);
    }
    private void heading(String text){add(content,label(text,20,INK,true),10);}
    private void card(String title,String detail,Runnable action){
        LinearLayout c=column();c.setPadding(dp(14),dp(12),dp(14),dp(12));c.setBackground(bg(Color.WHITE,10));
        add(c,label(title,16,INK,true),5);add(c,label(detail,14,MUTED,false),0);
        if(action!=null){c.setOnClickListener(v->action.run());c.setFocusable(true);c.setContentDescription(title+"，查看详情");}
        add(content,c,8);
    }
    private void personCard(Person p,String title,String detail,Runnable action){
        LinearLayout row=line();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(12),dp(12),dp(12));row.setBackground(bg(Color.WHITE,10));
        AvatarView avatar=new AvatarView(this,world.seed(),p.id());
        LinearLayout.LayoutParams portrait=new LinearLayout.LayoutParams(dp(64),dp(64));portrait.rightMargin=dp(12);row.addView(avatar,portrait);
        LinearLayout info=column();add(info,label(title,16,INK,true),5);add(info,label(detail,14,MUTED,false),0);
        row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        row.setOnClickListener(v->action.run());row.setFocusable(true);row.setContentDescription(title+"，查看人物档案");
        add(content,row,8);
    }
    private String cash(long cents){return String.format(Locale.CHINA,"%,.2f 元",cents/100.0);}
    private String region(long id){return world.regionPath(id);}
    private String orgName(long id){Organization o=world.organizations().get(id);return o==null?"无":o.name();}
    private void overview(){
        Person p=world.player();heading("个人档案");
        personCard(p,p.name()+"   "+p.age(world.date())+"岁",p.gender()+" · "+region(p.regionId())+"\n"+PersonLife.occupationName(world,p.id())+"\n现金 "+cash(Finance.cash(world,p.id())),()->personDetail(p));
        Profile profile=world.profile(p.id());
        dashboard();
        heading("今日主要行动 · 消耗1日");
        add(content,label("选择行动后所有 NPC 也各自度过一天。自动推进时将由角色自主安排日程。",13,MUTED,false),8);
        LinearLayout act1=line();equal(act1,actionButton(Action.WORK));equal(act1,actionButton(Action.STUDY));add(content,act1,7);
        LinearLayout act2=line();equal(act2,actionButton(Action.REST));equal(act2,actionButton(Action.EXERCISE));add(content,act2,7);
        LinearLayout act3=line();equal(act3,actionButton(Action.SOCIALIZE));equal(act3,actionButton(Action.FAMILY));add(content,act3,10);
        card("个人财务","净资产 "+cash(Finance.netWorth(world,p.id()))+"  ·  负债 "+cash(Finance.liabilities(world,p.id()))+"\n待结算收入 "+cash(world.accounts().get(p.id()).accruedIncome()),()->{selected=2;render();});
        Bureaucracy.Cadre cadre=world.cadres().get(p.id());
        card("职业与人事",Bureaucracy.identity(world,p.id()).label+" · "+cadre.grade().label+"\n"+(Bureaucracy.pending(world)==null?"查看岗位与选拔":"正在等待任职选拔"),()->{selected=3;render();});
        card("地方治理","查看地区公共服务、预算与政务项目。",()->{governanceRegion=0;selected=5;render();});
        card("组织政治",Politics.standing(world,p.id()).label+" · 公共声望 "+world.politics().get(p.id()).reputation()+"分",()->{politicsRegion=0;selected=6;render();});
        Integrity.Duty duty=Integrity.duty(world,p.id());
        card("利益与监督","地方私人投资 "+cash(Integrity.ventureWorth(world,p.id()))+(duty!=null&&duty.due()!=null?"\n待申报，截止 "+duty.due():"")+(Integrity.openCase(world,p.id())!=null?"\n存在待核查事项":""),()->{selected=7;render();});
        heading("生活状态");
        status("健康",profile.health(),TEAL);
        status("精力",profile.energy(),TEAL);
        status("压力",profile.stress(),Color.rgb(166,92,57));
        status("心情",profile.mood(),TEAL);
        card("能力与经历", "学历 "+profile.education().label+" · "+profile.background().label+" · "+profile.trait().label+"\n知识 "+profile.knowledge()+"  行政 "+profile.administration()+"  沟通 "+profile.communication()+"\n自律 "+profile.discipline()+"  抗压 "+profile.resilience()+"\n最近行动："+profile.lastAction().label,()->personDetail(p));
        heading("家庭");
        FamilyLife.Union union=FamilyLife.activeUnion(world,p.id());
        card("家庭发展",union==null?"未建立伴侣关系":union.status().label+" · "+personName(union.other(p.id()))+"\n子女 "+FamilyLife.children(world,p.id()).size()+" 人",()->{selected=8;render();});
        List<Person> members=PersonLife.household(world,p.id());
        if(members.isEmpty())card("独居","目前无同住家庭成员。",null);
        else for(Person q:members){
            Relationship rel=world.relationships().values().stream().filter(r->r.fromId()==p.id()&&r.toId()==q.id()).findFirst().orElse(null);
            personCard(q,q.name()+" · "+(rel==null?"家庭成员":rel.kind()),q.age(world.date())+"岁 · "+PersonLife.occupationName(world,q.id()),()->personDetail(q));
        }
        heading("世界状态");
        Economy.Snapshot local=Economy.report(world,p.regionId());
        card("居住地经济 · "+world.regions().get(p.regionId()).name(),"失业率 "+percent(local.unemployment())+" · 物价指数 "+index(local.price())+
             "\n名义GDP "+bigMoney(local.nominalGdp())+(local.days()==0?"（基准估算）":"（最近结算期）"),()->{economyRegion=p.regionId();selected=4;render();});
        card("东宁省测试世界","重点人物 "+world.persons().size()+"　家庭 "+world.households().size()+"\n行政区 "+world.regions().size()+"　组织 "+world.organizations().size()+"　岗位 "+world.positions().size()+"\n历史记录 "+world.events().size()+"　随机种子 "+world.seed(),null);
        heading("存档管理");
        LinearLayout row=line();equal(row,button("手动保存",()->slotDialog(true),true));equal(row,button("读取存档",()->slotDialog(false),false));add(content,row,8);
        add(content,button("新建世界",()->newWorldDialog(),false),12);
        card("开发说明","V0.12 安卓试玩构建准备：保留前十一模块，加入独立设备验收流程。",null);
    }
    private void status(String name,int value,int color){
        LinearLayout row=line();row.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption=label(name+"  "+value,14,INK,true);row.addView(caption,new LinearLayout.LayoutParams(dp(76),-2));
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);bar.setProgress(value);bar.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
        row.addView(bar,new LinearLayout.LayoutParams(0,dp(10),1));add(content,row,8);
    }
    private Button actionButton(Action action){
        long id=world.playerId();
        Button b=button(action.label,()->selectAction(action),true);
        boolean allowed=action==Action.SOCIALIZE?PersonLife.socialTargets(world,id).stream().anyMatch(p->PersonLife.blocked(world,id,action,p.id())==null):PersonLife.blocked(world,id,action,0)==null;
        b.setEnabled(allowed);if(!allowed)b.setAlpha(.45f);return b;
    }
    private void selectAction(Action action){
        if(action==Action.SOCIALIZE){
            List<Person> targets=PersonLife.socialTargets(world,world.playerId());
            if(targets.isEmpty()){toast("本地区暂无可互动人物");return;}
            String[] names=new String[targets.size()];
            for(int i=0;i<targets.size();i++){
                Person p=targets.get(i);names[i]=p.name()+" · "+PersonLife.occupationName(world,p.id());
            }
            new AlertDialog.Builder(this).setTitle("选择社交对象（1日）").setItems(names,(d,i)->perform(action,targets.get(i).id())).setNegativeButton("取消",null).show();
        }else perform(action,0);
    }
    private void perform(Action a,long target){
        try{new Engine(world).act(a,target);autoSave();render();toast("已完成"+a.label);}
        catch(IllegalArgumentException e){notice("不能行动",e.getMessage());}
    }
    private void people(){
        heading("人物名册 · "+world.persons().size()+"人");
        for(Person p:world.persons().values())personCard(p,p.name()+(p.id()==world.playerId()?"（玩家）":""),p.age(world.date())+"岁 · "+p.gender()+"\n"+PersonLife.occupationName(world,p.id())+" · "+world.profile(p.id()).lastAction().label,()->personDetail(p));
    }
    private void personDetail(Person p){
        StringBuilder b=new StringBuilder();
        Profile profile=world.profile(p.id());
        b.append("编号：").append(p.id()).append("\n出生日期：").append(p.birth()).append("\n年龄：").append(p.age(world.date())).append("\n地区：").append(region(p.regionId())).append("\n家庭：").append(world.households().get(p.householdId()).name()).append("\n职业：").append(PersonLife.occupationName(world,p.id())).append("\n个人总资产：").append(cash(world.personalAssets(p.id()))).append("\n现金：").append(cash(Finance.cash(world,p.id()))).append("\n投资：").append(cash(Finance.fund(world,p.id()))).append("\n负债：").append(cash(Finance.liabilities(world,p.id()))).append("\n净资产：").append(cash(Finance.netWorth(world,p.id())));
        b.append("\n\n【背景】\n").append(profile.education().label).append(" · ").append(profile.background().label).append(" · ").append(profile.trait().label);
        b.append("\n\n【能力】\n知识 ").append(profile.knowledge()).append("  行政 ").append(profile.administration()).append("  沟通 ").append(profile.communication()).append("\n自律 ").append(profile.discipline()).append("  抗压 ").append(profile.resilience());
        b.append("\n\n【状态】\n健康 ").append(profile.health()).append("  精力 ").append(profile.energy()).append("  压力 ").append(profile.stress()).append("  心情 ").append(profile.mood());
        b.append("\n工作 ").append(profile.workDays()).append("日 · 学习 ").append(profile.studyDays()).append("日 · 社交 ").append(profile.socialDays()).append("日");
        Bureaucracy.Cadre cadre=world.cadres().get(p.id());
        b.append("\n\n【组织人事】\n").append(Bureaucracy.identity(world,p.id()).label).append(" · ").append(cadre.grade().label).append("\n公职经历 ").append(cadre.serviceDays()).append("日");
        if(Bureaucracy.identity(world,p.id())==Bureaucracy.Identity.CIVIL_SERVICE)
            b.append(" · 近期考核 ").append(cadre.evaluation()).append(" · 组织评价 ").append(cadre.trust());
        b.append("\n\n【政治组织】").append(Politics.standing(world,p.id()).label).append(" · 公共声望 ").append(world.politics().get(p.id()).reputation());
        b.append("\n\n【私人经济利益】");
        for(Integrity.Stake s:Integrity.stakes(world,p.id()))b.append("\n").append(world.regions().get(s.region()).name()).append(" · ").append(s.kind().label).append(" · ").append(cash(Integrity.value(world,s)));
        if(Integrity.stakes(world,p.id()).isEmpty())b.append("\n暂无地方私人投资");
        b.append("\n\n【家庭关系】");
        FamilyLife.Union union=FamilyLife.activeUnion(world,p.id());b.append("\n").append(union==null?"暂无伴侣":union.status().label+" · "+personName(union.other(p.id())));
        FamilyLife.Parentage parentage=world.parentage().get(p.id());
        if(parentage!=null)b.append("\n父母：").append(personName(parentage.parentA())).append(" / ").append(personName(parentage.parentB()));
        for(Person child:FamilyLife.children(world,p.id()))b.append("\n子女：").append(child.name()).append(" · ").append(child.age(world.date())).append("岁");
        b.append("\n\n【职业记录】");
        for(Career c:profile.career())b.append("\n").append(c.since()).append(" · ").append(c.positionId()==0?c.occupation().label:world.positions().get(c.positionId()).name());
        b.append("\n\n【同住家人】");
        List<Person> family=PersonLife.household(world,p.id());if(family.isEmpty())b.append("\n暂无");
        for(Person member:family)b.append("\n").append(member.name()).append(" · ").append(member.age(world.date())).append("岁");
        b.append("\n\n【人际关系（此人对他人）】");
        int n=0;for(Relationship r:world.relationships().values())if(r.fromId()==p.id()){n++;b.append("\n").append(world.persons().get(r.toId()).name()).append(" · ").append(r.kind()).append(" · 好感 ").append(r.affinity()).append(" · 信任 ").append(r.trust()).append(" · 互动 ").append(r.interactions()).append("次");}
        if(n==0)b.append("\n暂无");
        LinearLayout view=column();view.setPadding(dp(20),dp(12),dp(20),dp(12));
        AvatarView avatar=new AvatarView(this,world.seed(),p.id());
        LinearLayout.LayoutParams portrait=new LinearLayout.LayoutParams(dp(88),dp(88));portrait.gravity=Gravity.CENTER_HORIZONTAL;portrait.bottomMargin=dp(12);view.addView(avatar,portrait);
        add(view,label(b.toString(),14,INK,false),4);ScrollView scroll=new ScrollView(this);scroll.addView(view);
        new AlertDialog.Builder(this).setTitle(p.name()).setView(scroll).setPositiveButton("关闭",null).show();
    }
    private void finances(){
        long id=world.playerId(),h=world.player().householdId();
        Finance.Account a=world.accounts().get(id),house=world.accounts().get(h);
        heading("个人账本");
        card("净资产   "+cash(Finance.netWorth(world,id)),"现金 "+cash(Finance.cash(world,id))+"\n综合投资基金 "+cash(Finance.fund(world,id))+"\n地方私人投资 "+cash(Integrity.ventureWorth(world,id))+"\n借款 "+cash(a.loan())+"  ·  生活费欠缴 "+cash(a.arrears()),null);
        card("本期待结算 · "+a.accrualDays()+"日","收入 "+cash(a.accruedIncome())+"\n按现有收入估算税费 "+cash(Economy.personalTax(a.accruedIncome()))+"\n个人生活费 "+cash(a.accruedCost())+"\n家庭共同费用总计 "+cash(house.accruedCost())+"（尚未分摊）\n每月1日结算上一月。",null);
        card("消费预算 · "+a.budget().label,"当前地区日费用 "+cash(Economy.indexedCost(world,world.player().regionId(),a.budget().dailyCost))+
            " / 日（物价指数 "+index(Economy.priceIndex(world,world.player().regionId()))+"）；不含共同生活费。点击修改。",()->budgetDialog());
        heading("金融操作");
        LinearLayout row1=line();equal(row1,button("投资买入",()->amountDialog("投资买入",Finance.cash(world,id),v->Finance.buy(world,v)),true));equal(row1,button("赎回投资",()->amountDialog("赎回投资",Finance.fund(world,id),v->Finance.sell(world,v)),false));add(content,row1,8);
        LinearLayout row2=line();equal(row2,button("申请借款",()->amountDialog("借款（游戏内）",a.arrears()>0?0:Math.max(0,Finance.borrowingLimit(world,id)-a.loan()),v->Finance.borrow(world,v)),false));equal(row2,button("偿还负债",()->amountDialog("偿还负债",Math.min(Finance.cash(world,id),Finance.liabilities(world,id)),v->Finance.repay(world,v)),false));add(content,row2,8);
        add(content,label("所有金额、利率和投资收益均为架空游戏规则。投资每月波动；借款每月计息并自动偿还，现金不足时生活费形成欠缴。",13,MUTED,false),10);
        heading("地方私人投资");
        card("独立私人股权","可配置县镇的服务业、民营建筑业及制造业。按各自地区经营状态月度估值与分红，盈亏计入个人资产。",()->{selected=7;render();});
        add(content,button("查看及管理私人投资",()->{selected=7;render();},true),8);
        heading("家庭共同账户");
        add(content,button("查看家庭成员及教育支出",()->{selected=8;render();},false),8);
        card(world.households().get(h).name(),"共同现金 "+cash(Finance.cash(world,h))+"\n共同负债 "+cash(Finance.liabilities(world,h))+"\n其中共同欠费 "+cash(house.arrears())+"\n家庭净资产 "+cash(Finance.netWorth(world,h))+"\n家庭账款独立于个人，月度按成员分摊共同费用。",null);
        if(house.arrears()>0){
            long payable=Math.min(Math.min(Finance.cash(world,id),house.arrears()),100_000_000L);
            add(content,button("偿还家庭欠费",()->amountDialog("用个人现金偿还家庭欠费",payable,v->Finance.payHouseholdArrears(world,v)),true),8);
        }
        add(content,button("追加家庭储备金",()->amountDialog("追加家庭储备金",Finance.cash(world,id),v->Finance.contribute(world,v)),true),12);
        heading("个人交易流水 · 最近30条");
        journal(id);
        heading("家庭交易流水 · 最近15条");
        journal(h);
    }
    private void journal(long owner){
        List<Finance.Entry> entries=Finance.entries(world,owner,owner==world.playerId()?30:15);
        if(entries.isEmpty()){card("暂无交易","首次结算或金融操作后生成流水。",null);return;}
        for(Finance.Entry e:entries){
            boolean secondary=e.otherOwnerId()==owner;long cashDelta=secondary?e.otherCashDelta():e.cashDelta();
            StringBuilder detail=new StringBuilder();
            if(cashDelta!=0)detail.append("现金 ").append(signed(cashDelta)).append("  ");
            if(!secondary){
                if(e.fundDelta()!=0)detail.append("投资 ").append(signed(e.fundDelta())).append("  ");
                if(e.loanDelta()!=0)detail.append("借款 ").append(signed(e.loanDelta())).append("  ");
                if(e.arrearsDelta()!=0)detail.append("欠费 ").append(signed(e.arrearsDelta()));
            }
            card(e.date()+" · "+e.type().label,detail.toString().trim(),null);
        }
    }
    private String signed(long v){return (v>=0?"+":"")+cash(v);}
    private void budgetDialog(){
        Finance.Budget[] options=Finance.Budget.values();String[] labels=new String[options.length];
        for(int i=0;i<options.length;i++)labels[i]=options[i].label+" · "+cash(Economy.indexedCost(world,world.player().regionId(),options[i].dailyCost))+" / 日";
        new AlertDialog.Builder(this).setTitle("选择未来每日个人预算").setItems(labels,(d,i)->{Finance.budget(world,options[i]);autoSave();render();}).setNegativeButton("取消",null).show();
    }
    private interface AmountCommand {void execute(long cents);}
    private void amountDialog(String title,long max,AmountCommand command){
        if(max<=0){notice(title,"目前没有可操作余额或额度。");return;}
        LinearLayout form=column();form.setPadding(dp(20),dp(10),dp(20),0);add(form,label("可用上限："+cash(max),14,MUTED,false),6);
        EditText amount=new EditText(this);amount.setHint("输入金额（元）");amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);add(form,amount,8);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setView(form).setPositiveButton("确认",null).setNegativeButton("取消",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                long cents=new java.math.BigDecimal(amount.getText().toString().trim()).movePointRight(2).longValueExact();
                if(cents<=0||cents>max)throw new IllegalArgumentException("金额超过可用余额或不为正数");
                command.execute(cents);autoSave();dialog.dismiss();render();toast("交易完成");
            }catch(IllegalArgumentException|ArithmeticException e){amount.setError(e.getMessage()==null?"请输入至多两位小数的有效金额":e.getMessage());}
        }));dialog.show();
    }
    private String positionTitle(long posId){
        Position pos=world.positions().get(posId);
        return pos==null?"无":orgName(pos.organizationId())+" · "+pos.name();
    }
    private void personnel(){
        long id=world.playerId(),post=Bureaucracy.currentPosition(world,id);
        Bureaucracy.Cadre c=world.cadres().get(id);Bureaucracy.Rule rule=world.rules().get(post);
        heading("干部档案");
        card("私人职业发展","查询职业招聘、技能要求及已有申请。",()->{selected=8;render();});
        card(Bureaucracy.identity(world,id).label+" · "+c.grade().label,
            "实际岗位："+positionTitle(post)+"\n公职累计 "+c.serviceDays()+"日｜现岗位 "+c.positionDays()+"日\n近期考核："+c.evaluation()+"分 · 组织评价："+c.trust()+"分\n当前工作日收入："+cash(Finance.dailyWage(world,id)),null);
        card("政治关系与组织身份",Politics.standing(world,id).label+" · 声望 "+world.politics().get(id).reputation()+"分",()->{politicsRegion=0;selected=6;render();});
        String hold=Integrity.promotionBlock(world,id);
        if(hold!=null)card("任用限制",hold,()->{selected=7;render();});
        Integrity.Duty disclosure=Integrity.duty(world,id);
        if(disclosure!=null&&disclosure.due()!=null)card("待申报利益","截止 "+disclosure.due(),()->{selected=7;render();});
        if(rule!=null){
            add(content,button("办理本级政务",()->{governanceRegion=Governance.jurisdiction(world,id);selected=5;render();},true),8);
            heading("岗位职责与权限");
            StringBuilder grants=new StringBuilder();
            for(Bureaucracy.Permission perm:Bureaucracy.permissions(world,id))grants.append(perm.label).append("  /  ");
            card("当前岗位级别："+rule.requiredRank().label,grants.toString()+"\n任命权属于相应组织，推荐不代表直接任命。",null);
            Bureaucracy.Task task=world.tasks().get(post);
            if(task!=null){
                card(task.title(),"截至 "+task.due()+"\n进度 "+task.progress()+" / "+task.required()+" · 近期工作 "+c.monthWorkDays()+"日",null);
                status("进度",task.progress()*100/task.required(),TEAL);
                add(content,actionButton(Action.WORK),10);
            }
            if(c.poorMonths()>0)card("考核警示","已连续 "+c.poorMonths()+" 次不合格；三次将触发免职。",null);
            if(Bureaucracy.permissions(world,id).contains(Bureaucracy.Permission.REVIEW)){
                heading("权限范围内的下属岗位");
                for(Position p:world.positions().values())if(Bureaucracy.canReview(world,id,p.id())){
                    Bureaucracy.Task t=world.tasks().get(p.id());Person employee=world.persons().get(p.occupantId());
                    card(positionTitle(p.id()),employee==null?"空缺":employee.name()+" · 考核 "+world.cadres().get(employee.id()).evaluation()+
                        (t==null?"":" · 任务 "+t.progress()+"/"+t.required()),employee==null?null:()->personDetail(employee));
                }
            }
        }
        if(post!=0)add(content,button("辞去当前组织职务",()->new AlertDialog.Builder(this).setTitle("确认辞职？").setMessage("岗位将重新开放，你转为待业，之后不再领取该岗位工资。").setNegativeButton("取消",null)
            .setPositiveButton("辞职",(d,k)->personnelCommand(()->Bureaucracy.resign(world))).show(),false),12);
        Bureaucracy.Application pending=Bureaucracy.pending(world);
        heading("任职申请");
        if(pending!=null){
            Bureaucracy.Opening opening=world.openings().get(pending.openingId());
            card("待选拔 · "+positionTitle(opening.positionId()),"选拔日期："+opening.deadline()+"\n等待组织比较候选人，期间可正常工作学习。",null);
            add(content,button("撤回申请",()->personnelCommand(()->Bureaucracy.withdraw(world)),false),10);
        }else card("暂无待决申请","从下方岗位中选择报名。初次入职限本县和乡镇事务专员；在职晋升须满足任职年限、学历及考核。",null);
        List<Bureaucracy.Opening> openings=Bureaucracy.activeOpenings(world);
        long available=openings.stream().filter(o->Bureaucracy.eligibility(world,id,o)==null).count();
        heading("任命选拔 · 可报名 "+available+" / "+openings.size());
        add(content,button(allVacancies?"仅看可参与岗位":"显示全部空缺及门槛",()->{allVacancies=!allVacancies;render();},false),8);
        int shown=0;
        for(Bureaucracy.Opening o:openings){
            String reason=Bureaucracy.eligibility(world,id,o);
            boolean mayRecommend=!Bureaucracy.recommendationCandidates(world,o.id()).isEmpty();
            if(!allVacancies&&reason!=null&&!mayRecommend)continue;
            Bureaucracy.Rule requirement=world.rules().get(o.positionId());shown++;
            card(positionTitle(o.positionId()),requirement.requiredRank().label+" · "+requirement.minEducation().label+"及以上\n截止 "+o.deadline()+" · "+(reason==null?"可报名":reason)+(mayRecommend?" · 可推荐":""),()->openingDetail(o));
        }
        if(shown==0)card("暂时无符合条件的空缺","岗位随NPC晋升、退休、免职与辞职不断变化。可显示全部空缺查看具体门槛。",null);
        heading("报名历史");
        List<Bureaucracy.Application> applications=new ArrayList<>(world.applications().values());Collections.reverse(applications);
        if(applications.isEmpty())card("暂无报名记录","选拔结束后在这里查看结果与候选人比较。",null);
        for(int i=0;i<Math.min(12,applications.size());i++){
            Bureaucracy.Application a=applications.get(i);Bureaucracy.Opening o=world.openings().get(a.openingId());
            card(positionTitle(o.positionId()),a.submitted()+" · "+applicationStatus(a.status())+"\n"+a.reason()+
                (a.score()<0?"":"｜本人 "+a.score()+"分")+(a.winnerScore()<0?"":"｜录用 "+a.winnerScore()+"分"),()->openingDetail(o));
        }
        heading("年度考核");
        boolean any=false;List<Bureaucracy.AnnualReview> reviews=world.reviews();
        for(int i=reviews.size()-1;i>=0;i--){Bureaucracy.AnnualReview r=reviews.get(i);if(r.personId()==id){any=true;card(r.year()+"年度 · "+r.rating(),r.score()+"分 · 有效考核 "+r.months()+"个月",null);}}
        if(!any)card("暂无年度考核","年末汇总实际在岗月份的考核。",null);
    }
    private String applicationStatus(Bureaucracy.ApplicationStatus status){return switch(status){
        case PENDING->"待选拔";case SELECTED->"录用";case REJECTED->"未录用";case WITHDRAWN->"已撤回";
    };}
    private void personnelCommand(Runnable action){
        try{action.run();autoSave();render();}catch(IllegalArgumentException e){notice("操作未完成",e.getMessage());}
    }
    private void openingDetail(Bureaucracy.Opening opening){
        Bureaucracy.Rule r=world.rules().get(opening.positionId());
        StringBuilder message=new StringBuilder("岗位级别："+r.requiredRank().label+"\n最低学历："+r.minEducation().label+"\n任命机关："+Bureaucracy.authorityName(world,opening.positionId())+"\n选拔日期："+opening.deadline());
        if(opening.status()==Bureaucracy.OpeningStatus.OPEN){
            String why=Bureaucracy.eligibility(world,world.playerId(),opening);
            message.append("\n本人资格：").append(why==null?"符合条件":why);
            message.append("\n\n录用按能力、工作记录、任职经历、组织评价、有限政治关系评分及少量确定性变动综合比较；满分能力并不绕过资格。");
            if(opening.recommendedId()!=0)message.append("\n组织推荐：").append(world.persons().get(opening.recommendedId()).name());
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(positionTitle(opening.positionId())).setMessage(message.toString()).setNegativeButton("关闭",null);
            if(why==null&&Bureaucracy.pending(world)==null)dialog.setPositiveButton("报名",(d,i)->personnelCommand(()->Bureaucracy.apply(world,opening.id())));
            if(!Bureaucracy.recommendationCandidates(world,opening.id()).isEmpty())dialog.setNeutralButton("推荐",(d,i)->nominationDialog(opening.id()));
            dialog.show();
        }else{
            message.append("\n有效候选人 ").append(opening.candidateCount()).append(" 人");
            if(opening.winnerId()==0)message.append("\n未录用任何候选人");else message.append("\n录用：").append(world.persons().get(opening.winnerId()).name());
            message.append("\n\n候选人排名（前3）");
            for(Bureaucracy.Score score:opening.top()){
                message.append("\n").append(world.persons().get(score.personId()).name()).append("  ").append(score.total()).append("分")
                    .append("\n能力 ").append(score.merit()).append("｜业绩 ").append(score.workRecord()).append("｜年限 ").append(score.seniority())
                    .append("｜评价 ").append(score.trust()).append("｜推荐 ").append(score.recommendation()).append("｜浮动 ").append(score.variation()).append("｜政治关系 ").append(score.politics());
            }
            notice(positionTitle(opening.positionId()),message.toString());
        }
    }
    private void nominationDialog(long opening){
        List<Person> candidates=Bureaucracy.recommendationCandidates(world,opening);
        if(candidates.isEmpty()){toast("暂无符合条件的推荐对象");return;}
        String[] names=new String[candidates.size()];for(int i=0;i<names.length;i++){Person p=candidates.get(i);names[i]=p.name()+" · "+Bureaucracy.identity(world,p.id()).label;}
        new AlertDialog.Builder(this).setTitle("向任命机关推荐候选人").setItems(names,(d,i)->personnelCommand(()->Bureaucracy.recommend(world,opening,candidates.get(i).id()))).setNegativeButton("取消",null).show();
    }
    private String bigMoney(long cents){double yuan=cents/100.0;if(Math.abs(yuan)>=1e8)return String.format(Locale.CHINA,"%,.2f 亿元",yuan/1e8);
        if(Math.abs(yuan)>=10000)return String.format(Locale.CHINA,"%,.2f 万元",yuan/10000);return cash(cents);}
    private String index(int value){return String.format(Locale.CHINA,"%.2f",value/100.0);}
    private String percent(double value){return String.format(Locale.CHINA,"%.2f%%",value);}
    private String growth(Double v){return v==null?"暂无可比数据":String.format(Locale.CHINA,"%+.2f%%",v);}
    private void economy(){
        if(!world.regions().containsKey(economyRegion))economyRegion=Economy.countryId(world);
        long regionId=economyRegion;Region region=world.regions().get(regionId);
        Economy.Snapshot s=Economy.report(world,regionId);
        heading("宏观经济 · "+region.name());
        add(content,button("切换地区",()->economyRegionDialog(),false),8);
        String period=s.days()==0?"开局经济基准估算（尚无已结算历史）":s.month().toString().substring(0,7)+" · "+s.days()+"日结算";
        card("统计期",period+"\n"+world.regionPath(regionId),null);
        card("名义 GDP  "+bigMoney(s.nominalGdp()),"实际GDP（基期价格） "+bigMoney(s.realGdp())+
            "\n年化估算 "+bigMoney(s.annualizedGdp())+"（并非已实现全年GDP）\n实际GDP环比 "+growth(Economy.growth(world,regionId,false))+"｜同比 "+growth(Economy.growth(world,regionId,true)),null);
        card("人口与就业","人口 "+String.format(Locale.CHINA,"%,d",s.population())+"\n劳动力 "+String.format(Locale.CHINA,"%,d",s.laborForce())+
            " · 就业 "+String.format(Locale.CHINA,"%,d",s.employed())+"\n失业率 "+percent(s.unemployment()),null);
        card("价格、收入与消费","物价指数 "+index(s.price())+" · 月度通胀 "+growth(Economy.inflation(world,regionId))+
            "\n工资指数 "+index(s.wage())+" · 需求指数 "+index(s.demand())+"\n居民消费估算 "+bigMoney(s.consumption()),null);
        heading("产业与所有制");
        if(s.nominalGdp()>0){
            macroShare("农业",s.agriculture(),s.nominalGdp(),Color.rgb(99,144,92));
            macroShare("工业",s.industry(),s.nominalGdp(),Color.rgb(66,119,151));
            macroShare("服务业",s.services(),s.nominalGdp(),Color.rgb(180,132,73));
            macroShare("国有经济",s.publicGdp(),s.nominalGdp(),TEAL);
            macroShare("民营经济",s.nominalGdp()-s.publicGdp(),s.nominalGdp(),Color.rgb(115,112,146));
        }
        List<Economy.Snapshot> history=Economy.history(world,regionId,12);
        heading("最近12期趋势");
        chart("实际 GDP（亿元，完整月份）",history,EconomyChartView.Metric.REAL_GDP);
        chart("失业率",history,EconomyChartView.Metric.UNEMPLOYMENT);
        chart("物价指数（开局 = 100）",history,EconomyChartView.Metric.PRICE);
        heading("本级财政");
        Economy.Treasury treasury=world.treasuries().get(regionId);
        Economy.FiscalReport fiscal=Economy.lastFiscal(world,regionId);
        card("国库余额 "+bigMoney(treasury.cash()),"政府债务 "+bigMoney(treasury.debt())+
            (fiscal==null?"\n尚未发生月度财政结算":"\n本期财政收支差额 "+bigMoney(fiscal.balance())),null);
        if(fiscal!=null){
            card("本级收入","税收分成 "+bigMoney(fiscal.tax())+"\n国企分红 "+bigMoney(fiscal.dividends())+
                "\n上级转移支付 "+bigMoney(fiscal.transferIn()),null);
            card("本级支出","行政与公共服务 "+bigMoney(fiscal.operations())+"\n公共投资 "+bigMoney(fiscal.investment())+
                "\n债务利息 "+bigMoney(fiscal.interest())+"\n下级转移支付 "+bigMoney(fiscal.transferOut())+
                "\n新增债务 "+bigMoney(fiscal.borrowing())+" · 偿还本金 "+bigMoney(fiscal.repayment()),null);
        }
        heading("辖区合并财政");
        Economy.FiscalSummary consolidated=Economy.consolidatedFiscal(world,regionId);
        card("辖区全部国库（含下级）","现金 "+bigMoney(Economy.consolidatedCash(world,regionId))+
            "\n债务 "+bigMoney(Economy.consolidatedDebt(world,regionId))+
            (consolidated==null?"":"\n税收 "+bigMoney(consolidated.tax())+" · 国企分红 "+bigMoney(consolidated.dividends())+
              "\n对外净转移 "+bigMoney(consolidated.netTransfers())+"\n合并收支差额 "+bigMoney(consolidated.balance()))+
            "\n内部转移不重复计入合并财政。",null);
        heading("企业经营");
        List<Economy.Producer> companies=Economy.producers(world,regionId);
        card(companies.size()+"个生产主体","包含具名企业和独立行业集合。行业集合已扣除具名企业，避免重复计算GDP。",null);
        for(Economy.Producer p:companies)if(p.organizationId()!=0){
            Economy.FirmReport f=Economy.lastFirm(world,p.id());
            card(p.name(),p.ownership().label+" · "+p.sector().label+" · 员工 "+String.format(Locale.CHINA,"%,d",p.workers())+
                (f==null?"":"\n本期营收 "+bigMoney(f.sales())+" · 利润 "+bigMoney(f.profit())),()->companyDetail(p));
        }
        add(content,button("查看全部行业经营主体",()->producerDialog(regionId),false),8);
        add(content,label("本页为架空游戏经济统计。重点NPC为独立样本，其税费不会额外重复叠加到宏观税收。",13,MUTED,false),0);
    }
    private void macroShare(String name,long amount,long total,int color){
        int ratio=(int)(amount*100L/total);status(name,ratio,color);
        add(content,label(bigMoney(amount)+" ｜ "+percent(amount*100.0/total),12,MUTED,false),8);
    }
    private void chart(String title,List<Economy.Snapshot> values,EconomyChartView.Metric metric){
        LinearLayout view=column();view.setPadding(dp(9),dp(8),dp(9),dp(4));view.setBackground(bg(Color.WHITE,10));
        add(view,label(title,14,INK,true),4);
        EconomyChartView chart=new EconomyChartView(this,values,metric);view.addView(chart,new LinearLayout.LayoutParams(-1,dp(132)));
        add(content,view,8);
    }
    private void economyRegionDialog(){
        List<Region> regions=new ArrayList<>(world.regions().values());String[] choices=new String[regions.size()];
        for(int i=0;i<choices.length;i++)choices[i]=world.regionPath(regions.get(i).id());
        new AlertDialog.Builder(this).setTitle("选择经济统计地区").setItems(choices,(d,i)->{economyRegion=regions.get(i).id();render();}).setNegativeButton("取消",null).show();
    }
    private void producerDialog(long regionId){
        List<Economy.Producer> producers=Economy.producers(world,regionId);String[] names=new String[producers.size()];
        for(int i=0;i<names.length;i++){Economy.Producer p=producers.get(i);names[i]=p.name()+" · "+p.workers()+"人";}
        new AlertDialog.Builder(this).setTitle("生产主体名册").setItems(names,(d,i)->companyDetail(producers.get(i))).setNegativeButton("关闭",null).show();
    }
    private void companyDetail(Economy.Producer p){
        Economy.FirmReport f=Economy.lastFirm(world,p.id());
        StringBuilder b=new StringBuilder(p.ownership().label+" · "+p.sector().label+"\n"+world.regionPath(p.regionId())+
            "\n员工 "+String.format(Locale.CHINA,"%,d",p.workers())+" 人\n资本存量 "+bigMoney(p.capital())+
            "\n现金 "+bigMoney(p.cash())+"\n企业债务 "+bigMoney(p.debt())+"\n生产率指数 "+index(p.productivity()));
        if(f==null)b.append("\n尚未完成首月经营结算");
        else b.append("\n\n【最近一期经营】\n销售额 ").append(bigMoney(f.sales())).append("\n中间投入 ").append(bigMoney(f.inputs()))
            .append("\n增加值 ").append(bigMoney(f.valueAdded())).append("\n工资总额 ").append(bigMoney(f.wages()))
            .append("\n企业税 ").append(bigMoney(f.businessTax())).append("\n代扣工资税 ").append(bigMoney(f.payrollTax()))
            .append("\n债务利息 ").append(bigMoney(f.interest())).append("\n折旧 ").append(bigMoney(f.depreciation()))
            .append("\n税后利润 ").append(bigMoney(f.profit())).append("\n国企分红 ").append(bigMoney(f.dividends()))
            .append("\n新增资本投资 ").append(bigMoney(f.investment())).append("\n借款 / 偿债 ").append(bigMoney(f.borrowing())).append(" / ").append(bigMoney(f.repayment()));
        notice(p.name(),b.toString());
    }
    private String personName(long id){Person p=world.persons().get(id);return p==null?"无":p.name();}
    private String budgetText(Governance.Spec s){
        return "规模 "+s.scale()+"%（基准=100%）\n公共服务 "+s.service()+"% · 民生 "+s.welfare()+"%\n基建 "+s.infrastructure()+"% · 产业 "+s.industry()+"%";
    }
    private String projectStatus(Governance.ProjectStatus s){return switch(s){
        case PROPOSED->"待审";case ACTIVE->"执行中";case COMPLETED->"已建成";case REJECTED->"未获批准";case CANCELLED->"已终止";
    };}
    private String budgetStatus(Governance.Decision s){return switch(s){
        case PENDING->"待审";case APPROVED->"已批准";case REJECTED->"未获批准";case WITHDRAWN->"已撤回";
    };}
    private void governanceCommand(Runnable r){
        try{r.run();autoSave();render();}catch(IllegalArgumentException e){notice("暂不能办理",e.getMessage());}
    }
    private void governance(){
        long actor=world.playerId(),own=Governance.jurisdiction(world,actor);
        if(!world.regions().containsKey(governanceRegion))governanceRegion=own==0?world.player().regionId():own;
        long area=governanceRegion;
        Region r=world.regions().get(area);Governance.State s=world.governance().get(area);
        heading("地方治理 · "+r.name());
        LinearLayout nav=line();equal(nav,button("切换地区",()->governanceRegionDialog(),false));
        if(own!=0)equal(nav,button("返回任职地区",()->{governanceRegion=own;render();},false));add(content,nav,8);
        String access=own!=area?"仅可查阅":Governance.mayApprove(world,actor,area)?"正职 · 可审批预算与项目":Governance.mayBudget(world,actor,area)?"副职 · 可拟定预算、提交及执行项目":"专员 · 可提交及执行本级项目";
        card("本级政务权限",world.regionPath(area)+"\n负责人："+personName(Governance.chief(world,area))+"\n你的权限："+access,null);
        heading("公共治理指标 · 满分100");
        status("教育",s.education()/100,TEAL);status("医疗",s.health()/100,TEAL);status("民生",s.welfare()/100,TEAL);
        status("基建",s.infrastructure()/100,TEAL);status("营商",s.business()/100,TEAL);status("满意度",s.satisfaction()/100,TEAL);
        status("治理考核",s.performance(),TEAL);
        card("当前治理议题",String.join("\n",Governance.issues(world,area)),null);
        heading("预算与财政");
        Politics.Agenda politicalAdvice=Politics.advisory(world,area);
        if(politicalAdvice!=null){
            card("组织议事建议",politicalAdvice.label+" · "+politicalAdvice.preset.label+"\n仅为政策建议，须由具有行政权限的人员提出或审批。",null);
            if(Governance.budgetBlock(world,actor,area,politicalAdvice.preset.spec)==null)
                add(content,button("据建议拟定预算",()->confirmBudget(area,politicalAdvice.preset.spec),false),8);
        }
        java.time.LocalDate month=world.date().withDayOfMonth(1);
        card("本月预算",budgetText(Governance.plan(world,area,month)),null);
        card("下月预算",budgetText(Governance.plan(world,area,month.plusMonths(1))),null);
        Governance.Spend spend=Governance.lastSpend(world,area);Economy.Treasury treasury=world.treasuries().get(area);
        card("本级国库","现金 "+bigMoney(treasury.cash())+"\n政府债务 "+bigMoney(treasury.debt()),null);
        if(spend!=null)card(spend.month().toString().substring(0,7)+" 实际公共支出", "公共服务 "+bigMoney(spend.service())+"\n民生保障 "+bigMoney(spend.welfare())+"\n基础设施 "+bigMoney(spend.infrastructure())+"\n产业扶持 "+bigMoney(spend.industry())+"\n合计 "+bigMoney(spend.total())+"\n其中项目拨款 "+bigMoney(spend.projectFunding())+"（已含于上述支出）",null);
        Governance.BudgetOrder pending=Governance.pendingBudget(world,area);
        if(pending!=null){
            card("待审预算 · "+personName(pending.authorId()),budgetText(pending.spec())+"\n提交 "+pending.submitted(),null);
            Integrity.Referral ref=Integrity.referral(world,Integrity.ReferralKind.BUDGET,pending.id());
            if(ref!=null)card("预算已移交独立审核","最早审核 "+ref.due(),()->referralDetail(ref.id()));
            else if(Governance.mayApprove(world,actor,area)){
                if(!Integrity.budgetConflicts(world,actor,area,pending.spec()).isEmpty()){
                    card("存在家庭利益关联","不得自行批准或驳回此预算。",null);
                    add(content,button("申请职务回避",()->integrityCommand(()->Integrity.recuse(world,Integrity.ReferralKind.BUDGET,pending.id())),true),8);
                }else{
                    LinearLayout row=line();equal(row,button("批准",()->governanceCommand(()->Governance.decideBudget(world,pending.id(),true)),true));
                    equal(row,button("驳回",()->governanceCommand(()->Governance.decideBudget(world,pending.id(),false)),false));add(content,row,8);
                }
            }
        }else if(Governance.mayBudget(world,actor,area))add(content,button("拟定下月预算",()->budgetDialog(area),true),8);
        List<Governance.BudgetOrder> orders=new ArrayList<>(world.budgetOrders().values());Collections.reverse(orders);
        int n=0;for(Governance.BudgetOrder o:orders)if(o.regionId()==area&&o.status()!=Governance.Decision.PENDING&&n++<3)
            card("预算记录 · "+budgetStatus(o.status()),o.submitted()+" · "+personName(o.authorId())+"\n"+o.reason()+(o.effectiveMonth()==null?"":"\n生效 "+o.effectiveMonth()),()->notice("预算详情",budgetText(o.spec())+"\n"+o.reason()));
        heading("公共项目");
        if(own==area)add(content,button("提出项目方案",()->projectDialog(area),true),8);
        if(own==area&&world.governanceFocus()!=0){
            Governance.Project focus=world.projects().get(world.governanceFocus());
            card("当前重点执行",focus.type().label+" · "+world.regions().get(focus.target()).name()+"\n工作 "+focus.work()+"/"+focus.requiredWork(),()->projectDetail(focus.id()));
            LinearLayout row=line();equal(row,actionButton(Action.WORK));equal(row,button("取消重点",()->governanceCommand(()->Governance.focus(world,0)),false));add(content,row,8);
        }
        List<Governance.Project> ps=new ArrayList<>(world.projects().values());Collections.reverse(ps);int history=0,shown=0;
        for(Governance.Project p:ps)if(p.sponsor()==area||p.target()==area){
            if(p.status()!=Governance.ProjectStatus.ACTIVE&&p.status()!=Governance.ProjectStatus.PROPOSED&&history++>=6)continue;
            shown++;card(p.type().label+" · "+projectStatus(p.status()),"目标 "+world.regions().get(p.target()).name()+" · 主办 "+world.regions().get(p.sponsor()).name()+"\n已拨 "+bigMoney(p.funded())+" / "+bigMoney(p.cost())+"\n行政执行 "+p.work()+"/"+p.requiredWork(),()->projectDetail(p.id()));
        }
        if(shown==0)card("暂无政务项目","项目提案、审批、拨款和建成均会保存。",null);
        heading("月度治理考核");
        List<Governance.Review> reviews=Governance.reviews(world,area,6);
        if(reviews.isEmpty())card("暂无记录","首月结算后生成治理评价。",null);
        for(Governance.Review v:reviews)card(v.month().toString().substring(0,7)+" · "+v.performance()+"分","居民满意度 "+index(v.satisfaction())+" · 营商 "+index(v.business())+"\n本级建成项目 "+v.completed()+" 项 · 治理记录 "+v.days()+" 日",null);
        add(content,label("预算与项目只使用公共财政；不进入个人账户。项目需拨款和执行均完成后验收。治理评价影响领导干部考核。",13,MUTED,false),0);
    }
    private void governanceRegionDialog(){
        List<Region> rs=new ArrayList<>(world.regions().values());
        String[] names=rs.stream().map(r->world.regionPath(r.id())).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("选择治理地区").setItems(names,(d,i)->{governanceRegion=rs.get(i).id();render();}).setNegativeButton("取消",null).show();
    }
    private void budgetDialog(long area){
        Governance.Preset[] presets=Governance.Preset.values();String[] options=new String[presets.length+1];
        for(int i=0;i<presets.length;i++)options[i]=presets[i].label+" · "+presets[i].spec.scale()+"%";
        options[presets.length]="自定义分项预算";
        new AlertDialog.Builder(this).setTitle("拟定下月预算").setItems(options,(d,i)->{
            if(i==presets.length)customBudget(area);else confirmBudget(area,presets[i].spec);
        }).setNegativeButton("取消",null).show();
    }
    private void confirmBudget(long area,Governance.Spec spec){
        boolean conflicted=!Integrity.budgetConflicts(world,world.playerId(),area,spec).isEmpty();
        boolean chief=Governance.mayApprove(world,world.playerId(),area);
        new AlertDialog.Builder(this).setTitle(chief?(conflicted?"提交并回避独立审核？":"批准下月预算？"):"提交预算审批？")
            .setMessage(budgetText(spec)+"\n从批准后的下一完整月份起执行。"+(chief&&conflicted?"\n本方案存在直接利益关联，提交后自动移交独立审核。":""))
            .setPositiveButton("确认",(d,i)->governanceCommand(()->Governance.submitBudget(world,area,spec))).setNegativeButton("取消",null).show();
    }
    private void customBudget(long area){
        Governance.Spec current=Governance.plan(world,area,world.date().withDayOfMonth(1).plusMonths(1));
        LinearLayout form=column();form.setPadding(dp(20),dp(4),dp(20),dp(8));
        String[] fields={"规模（75–120）","公共服务（至少20）","民生（至少10）","基建（至少5）","产业（至少5）"};
        int[] values={current.scale(),current.service(),current.welfare(),current.infrastructure(),current.industry()};EditText[] edits=new EditText[5];
        for(int i=0;i<5;i++){add(form,label(fields[i],13,INK,true),2);edits[i]=new EditText(this);edits[i].setInputType(android.text.InputType.TYPE_CLASS_NUMBER);edits[i].setText(String.valueOf(values[i]));add(form,edits[i],3);}
        ScrollView scroll=new ScrollView(this);scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("自定义预算 · 分项合计100%").setView(scroll).setPositiveButton("继续",null).setNegativeButton("取消",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            try{int[] x=new int[5];for(int i=0;i<5;i++)x[i]=Integer.parseInt(edits[i].getText().toString().trim());
                Governance.Spec chosen=new Governance.Spec(x[0],x[1],x[2],x[3],x[4]);dialog.dismiss();confirmBudget(area,chosen);
            }catch(IllegalArgumentException e){toast("预算无效：检查规模及各分项比例");}
        }));dialog.show();
    }
    private void projectDialog(long sponsor){
        List<Region> targets=new ArrayList<>();for(Region r:world.regions().values())if(Governance.mayProject(world,world.playerId(),sponsor,r.id()))targets.add(r);
        String[] names=targets.stream().map(r->world.regionPath(r.id())).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("选择项目实施地区").setItems(names,(d,i)->{
            long target=targets.get(i).id();Governance.ProjectType[] types=Governance.ProjectType.values();
            String[] choices=Arrays.stream(types).map(t->t.label+" · 计划 "+t.months+"月").toArray(String[]::new);
            new AlertDialog.Builder(this).setTitle("选择公共项目").setItems(choices,(x,k)->governanceCommand(()->Governance.propose(world,sponsor,target,types[k]))).setNegativeButton("取消",null).show();
        }).setNegativeButton("取消",null).show();
    }
    private void projectDetail(long id){
        Governance.Project p=world.projects().get(id);if(p==null)return;
        String msg="状态："+projectStatus(p.status())+"\n主办："+world.regionPath(p.sponsor())+"\n实施："+world.regionPath(p.target())+
            "\n提案人："+personName(p.authorId())+" · "+p.submitted()+"\n审批："+personName(p.decidedBy())+"\n预算 "+bigMoney(p.cost())+"\n已拨 "+bigMoney(p.funded())+
            "\n执行 "+p.work()+"/"+p.requiredWork()+"\n"+p.reason()+(p.closed()==null?"":"\n结束日期 "+p.closed());
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(p.type().label).setMessage(msg+(p.status()==Governance.ProjectStatus.ACTIVE&&!Integrity.projectConflicts(world,world.playerId(),p).isEmpty()?"\n本项目存在直接家庭利益关联，不能亲自执行或终止。":""));
        boolean approval=Governance.mayApprove(world,world.playerId(),p.sponsor());
        Integrity.Referral ref=Integrity.referral(world,Integrity.ReferralKind.PROJECT,id);
        if(ref!=null&&ref.status()==Integrity.ReferralStatus.PENDING)b.setPositiveButton("查看回避记录",(d,i)->referralDetail(ref.id())).setNegativeButton("关闭",null);
        else if(approval&&p.status()==Governance.ProjectStatus.PROPOSED){
            if(!Integrity.projectConflicts(world,world.playerId(),p).isEmpty())
                b.setMessage(msg+"\n存在家庭利益关联，不得自行审批。").setPositiveButton("申请回避",(d,i)->integrityCommand(()->Integrity.recuse(world,Integrity.ReferralKind.PROJECT,id))).setNegativeButton("关闭",null);
            else b.setPositiveButton("批准",(d,i)->governanceCommand(()->Governance.decideProject(world,id,true))).setNeutralButton("驳回",(d,i)->governanceCommand(()->Governance.decideProject(world,id,false))).setNegativeButton("关闭",null);
        }
        else if(Governance.canWork(world,world.playerId(),p)){
            b.setPositiveButton("设为重点",(d,i)->governanceCommand(()->Governance.focus(world,id))).setNegativeButton("关闭",null);
            if(approval&&Integrity.projectConflicts(world,world.playerId(),p).isEmpty())b.setNeutralButton("终止",(d,i)->new AlertDialog.Builder(this).setTitle("终止项目？").setMessage("已拨款不会退回；尚未拨款不再支出。").setNegativeButton("取消",null).setPositiveButton("确认终止",(x,y)->governanceCommand(()->Governance.cancel(world,id))).show());
        }else b.setPositiveButton("关闭",null);
        b.show();
    }
    private void politicsCommand(Runnable r){
        try{r.run();autoSave();render();}catch(IllegalArgumentException e){notice("暂不能办理",e.getMessage());}
    }
    private void politics(){
        long id=world.playerId(),own=Politics.branch(world,id);
        if(!world.regions().containsKey(politicsRegion))politicsRegion=own;
        long area=politicsRegion;
        Politics.Profile profile=world.politics().get(id);
        heading("政治组织 · 津兰公民发展党");
        card(Politics.standing(world,id).label,"所属支部："+world.regionPath(own)+"\n"+(profile.joined()==null?"尚未加入": "成员身份登记 "+profile.joined())+"\n组织职务与行政岗位相互独立。",null);
        status("公共声望",profile.reputation(),TEAL);
        Politics.Application application=Politics.pending(world,id);
        if(application!=null){
            card("成员申请 · 待审","提交 "+application.submitted()+"\n审核日期 "+application.due(),null);
            add(content,button("撤回申请",()->politicsCommand(()->Politics.withdraw(world)),false),8);
        }else if(!Politics.member(world,id)){
            String why=Politics.applicationBlock(world,id);
            if(why==null)add(content,button("申请加入政治组织",()->new AlertDialog.Builder(this).setTitle("提交成员申请？").setMessage("审核期30日。入会并不授予公职，也不增加工资。").setPositiveButton("申请",(d,i)->politicsCommand(()->Politics.apply(world))).setNegativeButton("取消",null).show(),true),8);
            else card("暂不能申请",why,null);
        }else{
            add(content,button("退出政治组织",()->new AlertDialog.Builder(this).setTitle("确认退出？").setMessage("将失去成员身份及委员会席位；行政岗位、个人经济与过往表决记录保留。").setPositiveButton("退出",(d,i)->politicsCommand(()->Politics.leave(world))).setNegativeButton("取消",null).show(),false),8);
        }
        List<Politics.Application> history=new ArrayList<>(world.politicalApplications().values());Collections.reverse(history);
        int h=0;for(Politics.Application a:history)if(a.personId()==id&&a.status()!=Politics.ApplicationStatus.PENDING&&h++<3)card("成员申请记录 · "+a.status().label,a.submitted()+" → "+a.decided()+"\n"+a.reason(),null);
        heading("政治关系与合作");
        List<Person> contacts=Politics.contacts(world,id);
        if(contacts.isEmpty())card("暂无组织联系人","加入组织或获任行政职务后，可与实际同事、直接上下级或同支部成员交流。",null);
        for(Person p:contacts){
            Politics.Tie toward=Politics.tie(world,p.id(),id),mine=Politics.tie(world,id,p.id());
            personCard(p,p.name()+" · "+Politics.standing(world,p.id()).label,PersonLife.occupationName(world,p.id())+
                "\n对你信任 "+toward.trust()+" · 合作 "+toward.cooperation()+" · 竞争 "+toward.rivalry()+
                "\n你对其信任 "+mine.trust(),()->politicsContact(p));
        }
        int past=0;for(Politics.Tie t:world.politicalTies().values())if(t.from()==id&&!Politics.related(world,id,t.to())&&past++<8){
            Person former=world.persons().get(t.to());Politics.Tie reverse=Politics.tie(world,t.to(),id);
            personCard(former,former.name()+" · 历史组织关系","对你信任 "+reverse.trust()+" · 合作 "+reverse.cooperation()+" · 竞争 "+reverse.rivalry()+"\n已不在当前正式交流范围",()->personDetail(former));
        }
        heading("支部委员会 · "+world.regions().get(area).name());
        LinearLayout row=line();equal(row,button("切换支部",()->politicsRegionDialog(),false));
        equal(row,button("我的支部",()->{politicsRegion=own;render();},false));add(content,row,8);
        Politics.Committee committee=world.committees().get(area);
        List<Person> members=Politics.members(world,area);
        card("委员会名册","登记 "+committee.appointed()+" · "+members.size()+"名成员\n每季度由组织根据综合表现任命最多3名委员，成员变动时补任。",null);
        if(committee.members().isEmpty())card("暂无委员","支部尚无符合任职条件的成员。",null);
        for(long person:committee.members()){
            Person p=world.persons().get(person);personCard(p,p.name()+" · "+Politics.standing(world,person).label,"公共声望 "+world.politics().get(person).reputation()+" · "+PersonLife.occupationName(world,person),()->personDetail(p));
        }
        add(content,button("查看全部支部成员",()->branchMembers(area),false),8);
        heading("内部议事");
        Politics.Meeting open=Politics.openMeeting(world,area);
        if(open!=null){
            card(open.agenda().label+" · "+open.status().label,"发起 "+personName(open.proposer())+" · "+open.opened()+"\n截止 "+open.deadline()+" · 已投 "+open.ballots().size()+"/"+open.voters().size(),()->meetingDetail(open.id()));
            if(Politics.voteBlock(world,id,open)==null)add(content,button("参与表决",()->voteDialog(open.id()),true),8);
            else if(open.voted(id))card("本人已表决","表决记录不可重复提交。",null);
        }else if(Politics.meetingBlock(world,id,area)==null)add(content,button("发起本季度议事",()->agendaDialog(),true),8);
        else card("暂无在办议事",area==own?Politics.meetingBlock(world,id,area):"可查阅其他支部的记录。",null);
        Politics.Agenda advice=Politics.advisory(world,area);
        if(advice!=null)card("有效组织建议",advice.label+" · 建议预算："+advice.preset.label+"\n实际预算仍由行政首长按财政权限决定。",null);
        List<Politics.Meeting> meetings=new ArrayList<>(world.politicalMeetings().values());Collections.reverse(meetings);
        int count=0;for(Politics.Meeting m:meetings)if(m.regionId()==area&&m.status()!=Politics.MeetingStatus.OPEN&&count++<8){
            card(m.agenda().label+" · "+m.status().label,m.closed()+"\n赞成 "+m.count(Politics.Vote.SUPPORT)+" · 反对 "+m.count(Politics.Vote.OPPOSE)+" · 弃权 "+m.count(Politics.Vote.ABSTAIN)+" · 名册 "+m.voters().size(),()->meetingDetail(m.id()));
        }
        add(content,label("合作、竞争、信任独立于私人好感。政治关系只对符合资格的在职候选人提供最多±4分的附加评分，不能直接决定任命。",13,MUTED,false),0);
    }
    private void politicsRegionDialog(){
        List<Region> regions=new ArrayList<>(world.regions().values());
        String[] names=regions.stream().map(r->world.regionPath(r.id())).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("选择支部").setItems(names,(d,i)->{politicsRegion=regions.get(i).id();render();}).setNegativeButton("取消",null).show();
    }
    private void branchMembers(long area){
        List<Person> members=Politics.members(world,area);
        if(members.isEmpty()){notice("支部成员","暂无成员");return;}
        String[] names=members.stream().map(p->p.name()+" · "+Politics.standing(world,p.id()).label).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("支部成员").setItems(names,(d,i)->personDetail(members.get(i))).setNegativeButton("关闭",null).show();
    }
    private void politicsContact(Person p){
        long id=world.playerId();Politics.Tie a=Politics.tie(world,id,p.id()),b=Politics.tie(world,p.id(),id);
        String why=Politics.contactBlock(world,id,p.id());
        String m="你的评价：信任 "+a.trust()+" · 合作 "+a.cooperation()+" · 竞争 "+a.rivalry()+"\n对方评价：信任 "+b.trust()+" · 合作 "+b.cooperation()+" · 竞争 "+b.rivalry()+"\n"+
            (why==null?"组织交流消耗1日（在岗干部按工作日，其他成员按学习日），每7日最多一次。":why);
        AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle(p.name()).setMessage(m).setNeutralButton("人物档案",(x,i)->personDetail(p)).setNegativeButton("关闭",null);
        if(why==null)d.setPositiveButton("组织交流",(x,i)->politicsCommand(()->new Engine(world).cooperate(p.id())));
        d.show();
    }
    private void agendaDialog(){
        Politics.Agenda[] agendas=Politics.Agenda.values();String[] items=Arrays.stream(agendas).map(a->a.label).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("选择议事主题").setItems(items,(d,i)->politicsCommand(()->Politics.convene(world,agendas[i]))).setNegativeButton("取消",null).show();
    }
    private void voteDialog(long meeting){
        Politics.Vote[] choices=Politics.Vote.values();String[] items=Arrays.stream(choices).map(v->v.label).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("提交表决 · 不可重复").setItems(items,(d,i)->politicsCommand(()->Politics.vote(world,meeting,choices[i]))).setNegativeButton("取消",null).show();
    }
    private void meetingDetail(long mid){
        Politics.Meeting m=world.politicalMeetings().get(mid);
        StringBuilder t=new StringBuilder("议题："+m.agenda().label+"\n支部："+world.regionPath(m.regionId())+"\n状态："+m.status().label+"\n发起："+personName(m.proposer())+"\n截止："+m.deadline()+"\n名册："+m.voters().size()+"人，过半赞成才通过。\n");
        if(m.status()!=Politics.MeetingStatus.OPEN){for(Politics.Ballot b:m.ballots())t.append("\n").append(personName(b.personId())).append(" · ").append(b.vote().label);}
        else t.append("\n议事进行中，结果将在截止后公布。");
        AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle("组织内部议事").setMessage(t.toString()).setNegativeButton("关闭",null);
        if(Politics.voteBlock(world,world.playerId(),m)==null)d.setPositiveButton("表决",(x,i)->voteDialog(mid));d.show();
    }
    private void integrityCommand(Runnable r){
        try{r.run();autoSave();render();}catch(IllegalArgumentException e){notice("暂不能办理",e.getMessage());}
    }
    private String stakeTitle(Integrity.Stake s){return world.regions().get(s.region()).name()+" · "+s.kind().label;}
    private void integrity(){
        long id=world.playerId();heading("个人经济利益");
        card("个人净资产 "+cash(Finance.netWorth(world,id)),"现金 "+cash(Finance.cash(world,id))+"\n地方私人投资 "+cash(Integrity.ventureWorth(world,id))+"\n私人投资与综合基金分别计价。",null);
        add(content,button("购入地方私人投资",()->ventureDialog(),true),8);
        List<Integrity.Stake> owned=Integrity.stakes(world,id);
        if(owned.isEmpty())card("暂无在持地方投资","可选择县或乡镇，每笔1000–50000元，最多3笔；存在盈亏风险。",null);
        for(Integrity.Stake s:owned)card(stakeTitle(s),"成本 "+cash(s.basis())+" · 当前 "+cash(Integrity.value(world,s))+"\n累计分红 "+cash(Integrity.dividends(world,s.assetId()))+"\n累计盈亏 "+signed(Integrity.gain(world,s)),()->stakeDetail(s.assetId()));
        int history=0;List<Integrity.Stake> all=new ArrayList<>(world.stakes().values());Collections.reverse(all);
        for(Integrity.Stake s:all)if(s.owner()==id&&s.closed()!=null&&history++<5)card("已退出 · "+stakeTitle(s),s.closed()+" · 累计盈亏 "+signed(Integrity.gain(world,s)),()->stakeDetail(s.assetId()));
        heading("同住家庭利益关联");
        List<Integrity.Stake> family=Integrity.householdStakes(world,id);
        boolean relative=false;
        for(Integrity.Stake s:family)if(s.owner()!=id){
            relative=true;Person p=world.persons().get(s.owner());
            personCard(p,p.name()+" · "+stakeTitle(s),"持有 "+cash(Integrity.value(world,s))+"\n属于该人物本人资产，与你形成家庭利益关联。",()->stakeDetail(s.assetId()));
        }
        if(!relative)card("暂无其他家庭成员的地方投资","同住家人的独立财务不归你支配。",null);
        heading("公职利益申报");
        Integrity.Duty duty=Integrity.duty(world,id);
        if(duty==null)card("当前非在岗行政人员","可依法取得私人投资。任公职后如果有实际相关家庭利益，将产生更新申报义务。",null);
        else{
            Integrity.Declaration last=world.declarations().get(duty.declarationId());
            card(duty.due()==null?"无待办申报":"待提交利益申报",(Governance.jurisdiction(world,id)==0?"原职位 ":"当前职位 ")+positionTitle(duty.positionId())+"\n"+(duty.due()==null?"无当前逾期义务":"截止 "+duty.due())+
                "\n本人及同住家庭共有 "+family.size()+"笔在持地方投资"+(last==null?"":"\n最近申报："+last.date()),null);
            add(content,button("提交当前利益与资产申报",()->new AlertDialog.Builder(this).setTitle("确认提交利益申报？").setMessage("登记本人净资产、同住家庭合计净资产及实际在持地方投资。申报不授予自审资格，也不变更任何资产。")
                .setPositiveButton("提交",(d,i)->integrityCommand(()->Integrity.declare(world))).setNegativeButton("取消",null).show(),true),8);
        }
        List<Integrity.Declaration> reports=new ArrayList<>(world.declarations().values());Collections.reverse(reports);int n=0;
        for(Integrity.Declaration d:reports)if(d.personId()==id&&n++<5)card("申报记录 · "+d.date(),"本人净值 "+cash(d.personalWorth())+"\n同住家庭合计净值 "+cash(d.householdWorth())+"\n登记利益 "+d.stakes().size()+"笔",()->notice("申报详情",positionTitle(d.positionId())+"\n登记日 "+d.date()+"\n登记项目 "+d.stakes().size()+"笔"));
        heading("回避及独立审查");
        boolean hasReferral=false;List<Integrity.Referral> refs=new ArrayList<>(world.referrals().values());Collections.reverse(refs);int count=0;
        for(Integrity.Referral r:refs)if((r.actor()==id||r.status()==Integrity.ReferralStatus.PENDING&&Integrity.reviewer(world,r)==id||r.reviewer()==id)&&count++<15){
            hasReferral=true;card(r.kind().label+" · "+r.status().label,world.regions().get(r.region()).name()+" · 发起 "+personName(r.actor())+"\n最早审核 "+r.due(),()->referralDetail(r.id()));
        }
        if(!hasReferral)card("暂无回避记录","与本人或同住家人利益直接相关的审批，在治理页申请回避，交上级独立审核。",null);
        heading("监督调查与处分");
        String hold=Integrity.promotionBlock(world,id);
        if(hold!=null)card("任用限制",hold,null);
        List<Integrity.Case> cases=new ArrayList<>(world.integrityCases().values());Collections.reverse(cases);boolean found=false;
        for(Integrity.Case c:cases)if(c.subject()==id){
            found=true;card("申报核查 · "+c.status().label,"立案 "+c.opened()+" · "+(c.closed()==null?"预计结案 "+c.deadline():"结案 "+c.closed())+"\n"+c.reason(),()->caseDetail(c.id()));
        }
        if(!found)card("暂无本人调查记录","逾期事实核查14日；补充申报及以往记录影响处分。",null);
        add(content,label("架空游戏规则：私人投资不等于公共项目拨款，没有公共资金流入私人账户。利益关联必须独立审核。",13,MUTED,false),0);
    }
    private void ventureDialog(){
        List<Region> regions=Integrity.markets(world,world.playerId());String[] labels=regions.stream().map(r->world.regionPath(r.id())).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("选择私人投资所在地区").setItems(labels,(d,i)->{
            long region=regions.get(i).id();Integrity.VentureKind[] kinds=Integrity.VentureKind.values();
            String[] opts=Arrays.stream(kinds).map(k->k.label).toArray(String[]::new);
            new AlertDialog.Builder(this).setTitle("选择投资行业").setItems(opts,(x,k)->amountDialog("购入 "+kinds[k].label+"（至少1000元）",Math.min(5_000_000,Finance.cash(world,world.playerId())),v->Integrity.buy(world,region,kinds[k],v))).setNegativeButton("取消",null).show();
        }).setNegativeButton("取消",null).show();
    }
    private void stakeDetail(long asset){
        Integrity.Stake s=world.stakes().get(asset);StringBuilder b=new StringBuilder("持有人 "+personName(s.owner())+"\n地区 "+world.regionPath(s.region())+"\n购入 "+s.opened()+"\n成本 "+cash(s.basis())+"\n当前估值 "+cash(Integrity.value(world,s))+"\n已分红 "+cash(Integrity.dividends(world,asset))+"\n出售所得 "+cash(Integrity.proceeds(world,asset))+"\n累计盈亏 "+signed(Integrity.gain(world,s)));
        if(s.closed()!=null)b.append("\n退出日期 ").append(s.closed());
        b.append("\n\n同地区同行业持有人（仅显示真实在持投资）");
        int peers=0;for(Integrity.Stake other:world.stakes().values())if(other.assetId()!=asset&&other.closed()==null&&other.region()==s.region()&&other.kind()==s.kind()){
            b.append("\n").append(personName(other.owner()));peers++;
        }if(peers==0)b.append("\n暂无");
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(stakeTitle(s)).setMessage(b.toString()).setNegativeButton("关闭",null);
        if(s.owner()==world.playerId()&&s.closed()==null)dialog.setPositiveButton("全部出售",(d,i)->new AlertDialog.Builder(this).setTitle("确认退出此项投资？").setMessage("按当前账面估值出售，资金进入本人现金。历史交易记录不删除。").setPositiveButton("出售",(x,k)->integrityCommand(()->Integrity.sell(world,asset))).setNegativeButton("取消",null).show());
        dialog.show();
    }
    private void referralDetail(long id){
        Integrity.Referral r=world.referrals().get(id);String title=r.kind().label+" · "+r.status().label;
        String detail=r.kind()==Integrity.ReferralKind.PROJECT?world.projects().get(r.referenceId()).type().label:budgetText(world.budgetOrders().get(r.referenceId()).spec());
        String m=detail+"\n区域 "+world.regionPath(r.region())+"\n原办理人 "+personName(r.actor())+"\n发起 "+r.opened()+"\n最早审核 "+r.due()+"\n"+(r.status()==Integrity.ReferralStatus.PENDING?"当前独立审核人 "+personName(Integrity.reviewer(world,r)):"审核人 "+personName(r.reviewer()))+"\n"+r.reason();
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(title).setMessage(m).setNegativeButton("关闭",null);
        if(Integrity.reviewBlock(world,world.playerId(),r)==null)b.setPositiveButton("独立批准",(d,i)->integrityCommand(()->Integrity.review(world,id,true))).setNeutralButton("驳回",(d,i)->integrityCommand(()->Integrity.review(world,id,false)));
        b.show();
    }
    private void caseDetail(long id){
        Integrity.Case c=world.integrityCases().get(id);StringBuilder b=new StringBuilder("原岗位 "+positionTitle(c.positionId())+"\n申报截止 "+c.missedDue()+"\n立案 "+c.opened()+"\n调查期限 "+c.deadline()+"\n"+c.reason());
        for(long sid:c.evidence()){Integrity.Stake s=world.stakes().get(sid);b.append("\n证据：").append(personName(s.owner())).append(" · ").append(stakeTitle(s));}
        if(c.promotionBlockedUntil()!=null)b.append("\n任用限制至 ").append(c.promotionBlockedUntil());
        notice(c.status().label,b.toString());
    }
    private void familyCommand(Runnable r){
        try{r.run();autoSave();render();}catch(IllegalArgumentException e){notice("暂不能办理",e.getMessage());}
    }
    private void family(){
        long id=world.playerId(),house=world.player().householdId();
        heading("家庭生活");
        card(world.households().get(house).name(),"共同净资产 "+cash(Finance.netWorth(world,house))+"\n家庭账户与每名成年人个人资产独立。",null);
        FamilyLife.Union union=FamilyLife.activeUnion(world,id);
        heading("伴侣与婚姻");
        if(union==null){
            card("尚未建立伴侣关系","成年且非亲属的角色可在同地区通过日常社交发展双向好感与信任。",null);
            add(content,button("查看可交往人物",()->datingDialog(),true),8);
        }else{
            Person mate=world.persons().get(union.other(id));
            Relationship a=FamilyLife.relation(world,id,mate.id()),b=FamilyLife.relation(world,mate.id(),id);
            personCard(mate,mate.name()+" · "+union.status().label,"关系开始 "+union.started()+"\n双方好感 "+a.affinity()+" / "+b.affinity()+" · 信任 "+a.trust()+" / "+b.trust(),()->personDetail(mate));
            Action action=union.status()==FamilyLife.UnionStatus.MARRIED?Action.FAMILY:Action.SOCIALIZE;
            add(content,button("陪伴伴侣 · 1日",()->perform(action,mate.id()),true),8);
            if(union.status()==FamilyLife.UnionStatus.DATING){
                String why=FamilyLife.marriageBlock(world,id);
                if(why==null)add(content,button("双方登记结婚",()->new AlertDialog.Builder(this).setTitle("组建独立家庭？").setMessage("双方迁入新的共同账户家庭。原有家庭账款按过往成员结算，个人资产不合并。").setPositiveButton("登记",(d,i)->familyCommand(()->FamilyLife.marry(world))).setNegativeButton("取消",null).show(),true),8);
                else card("结婚条件",why,null);
            }else{
                FamilyLife.Pregnancy pregnancy=FamilyLife.pregnancy(world,id);
                if(pregnancy==null){
                    String why=FamilyLife.childBlock(world,id);
                    if(why==null)add(content,button("共同制定生育计划",()->new AlertDialog.Builder(this).setTitle("确认生育计划？").setMessage("这是架空游戏的家庭发展事件。280日后新增一名独立子女并产生家庭抚养支出。").setPositiveButton("确认",(d,i)->familyCommand(()->FamilyLife.planChild(world))).setNegativeButton("取消",null).show(),true),8);
                    else card("当前生育计划条件",why,null);
                }
            }
            add(content,button(union.status()==FamilyLife.UnionStatus.MARRIED?"结束婚姻":"结束恋爱",()->new AlertDialog.Builder(this).setTitle("确认结束当前关系？").setMessage(union.status()==FamilyLife.UnionStatus.MARRIED?"双方个人资产保留，共同账户及同住子女留原家庭，伴侣另建家庭。已建立的生育计划不会被取消。":"关系转为前恋人，保留历史。").setPositiveButton("确认",(d,i)->familyCommand(()->FamilyLife.separate(world))).setNegativeButton("取消",null).show(),false),8);
        }
        FamilyLife.Pregnancy pending=FamilyLife.pregnancy(world,id);
        if(pending!=null)card("等待新成员","预计出生 "+pending.due()+"\n剩余 "+Math.max(0,pending.due().toEpochDay()-world.date().toEpochDay())+"日",null);
        heading("同住成员");
        List<Person> household=PersonLife.household(world,id);
        if(household.isEmpty())card("目前独居","家庭结构将随人物生活变化。",null);
        for(Person p:household){
            Relationship relation=FamilyLife.relation(world,id,p.id());
            personCard(p,p.name()+" · "+(relation==null?"家庭成员":relation.kind()),p.age(world.date())+"岁 · "+PersonLife.occupationName(world,p.id()),()->personDetail(p));
        }
        heading("子女教育与成长");
        List<Person> children=FamilyLife.children(world,id);
        if(children.isEmpty())card("暂无子女","新生儿拥有独立档案、家庭归属和账户，随时间成长。",null);
        for(Person child:children){
            FamilyLife.ChildPlan plan=world.childPlans().get(child.id());
            personCard(child,child.name()+" · "+child.age(world.date())+"岁",world.profile(child.id()).education().label+" · "+PersonLife.occupationName(world,child.id())+
                (plan==null?"":"\n教育路径 "+plan.track().label)+(FamilyLife.dependent(world,child.id())?"\n抚养额外日支出 "+cash(Economy.indexedCost(world,child.regionId(),FamilyLife.childDailyCost(world,child.id()))):"\n已独立就业")+
                (child.householdId()==house?"":" · 异户"),()->personDetail(child));
            if(FamilyLife.educationBlock(world,child.id(),FamilyLife.SchoolTrack.GENERAL)==null)
                add(content,button("选择 "+child.name()+" 后续教育",()->educationDialog(child.id()),false),8);
        }
        heading("健康与生活事件");
        List<Person> participants=new ArrayList<>();participants.add(world.player());participants.addAll(household);boolean sick=false;
        for(Person p:participants){
            FamilyLife.Illness i=FamilyLife.illness(world,p.id());if(i==null)continue;sick=true;
            personCard(p,p.name()+" · 健康事件", "游戏事件等级 "+i.severity()+" · "+(i.treated()==null?"尚未处理":"已处理")+"\n预计结束 "+i.due(),()->personDetail(p));
            if(FamilyLife.treatmentBlock(world,p.id())==null)add(content,button("处理 "+p.name()+" 健康事件 · 1日",()->new AlertDialog.Builder(this).setTitle("处理健康事件？").setMessage("消耗1日，当前预计支出 "+cash(Economy.indexedCost(world,p.regionId(),12_000L*i.severity()))+"；费用如不足将计入账户欠款。所有参数均为架空玩法。").setPositiveButton("确认",(d,k)->familyCommand(()->new Engine(world).seekCare(p.id()))).setNegativeButton("取消",null).show(),true),8);
        }
        if(!sick)card("暂无进行中的健康事件","人物年龄、健康及生活状态影响游戏事件。NPC也会自主处理。",null);
        List<FamilyLife.LifeCost> costs=new ArrayList<>(world.lifeCosts());Collections.reverse(costs);int n=0;
        for(FamilyLife.LifeCost c:costs)if((c.owner()==id||world.households().containsKey(c.owner())&&FamilyLife.memberOn(world,id,c.owner(),c.date()))&&n++<6)card(c.date()+" · "+c.kind().label,cash(c.amount())+" · 已记入实际账本",null);
        heading("私人职业招聘");
        card("目前职业 · "+PersonLife.occupationName(world,id),"工作日收入 "+cash(Finance.dailyWage(world,id))+"\n申请民间职业与行政选拔相互独立，不能兼任在岗组织职务。",null);
        FamilyLife.Job job=FamilyLife.pendingJob(world,id);
        if(job!=null){
            card(job.occupation().label+" · 申请待回复","提交 "+job.submitted()+"\n回复日期 "+job.due(),null);
            add(content,button("撤回招聘申请",()->familyCommand(()->FamilyLife.withdrawJob(world)),false),8);
        }else add(content,button("查看私人招聘",()->jobDialog(),true),8);
        List<FamilyLife.Job> jobs=new ArrayList<>(world.jobs().values());Collections.reverse(jobs);int shown=0;
        for(FamilyLife.Job v:jobs)if(v.person()==id&&v.status()!=FamilyLife.JobStatus.PENDING&&shown++<5)card(v.occupation().label+" · "+v.status().label,v.submitted()+" → "+v.decided(),null);
        heading("感情经历");
        List<FamilyLife.Union> unions=new ArrayList<>(world.unions().values());Collections.reverse(unions);
        for(FamilyLife.Union u:unions)if(u.other(id)!=0&&u.status()==FamilyLife.UnionStatus.ENDED)card(personName(u.other(id))+" · "+(u.married()==null?"前恋人":"前配偶"),u.started()+" → "+u.ended(),null);
    }
    private void datingDialog(){
        long id=world.playerId();
        List<Person> candidates=new ArrayList<>();for(Person p:PersonLife.socialTargets(world,id)){
            String why=FamilyLife.datingBlock(world,id,p.id());if(why==null||why.startsWith("双方好感"))candidates.add(p);
        }
        if(candidates.isEmpty()){notice("可交往人物","暂无合适的同地区成年单身人物。");return;}
        String[] labels=candidates.stream().map(p->{Relationship a=FamilyLife.relation(world,id,p.id()),b=FamilyLife.relation(world,p.id(),id);return p.name()+" · "+p.age(world.date())+"岁 · 双向好感 "+(a==null?0:a.affinity())+"/"+(b==null?0:b.affinity());}).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("可交往人物").setItems(labels,(d,i)->datingDetail(candidates.get(i))).setNegativeButton("关闭",null).show();
    }
    private void datingDetail(Person p){
        long id=world.playerId();Relationship a=FamilyLife.relation(world,id,p.id()),b=FamilyLife.relation(world,p.id(),id);String why=FamilyLife.datingBlock(world,id,p.id());
        String detail="双方好感 "+(a==null?0:a.affinity())+" / "+(b==null?0:b.affinity())+"\n双方信任 "+(a==null?20:a.trust())+" / "+(b==null?20:b.trust())+"\n"+(why==null?"双方达到建立恋爱关系条件":why);
        AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle(p.name()).setMessage(detail).setNegativeButton("关闭",null);
        if(why==null)d.setPositiveButton("确认恋爱",(x,k)->familyCommand(()->FamilyLife.date(world,p.id())));
        if(PersonLife.blocked(world,id,Action.SOCIALIZE,p.id())==null)d.setNeutralButton("交流1日",(x,k)->perform(Action.SOCIALIZE,p.id()));
        d.show();
    }
    private void educationDialog(long child){
        FamilyLife.SchoolTrack[] tracks=FamilyLife.SchoolTrack.values();
        String[] opts={"普通教育 · 18岁进入职员职业","职业教育 · 18岁成为技术人员","高等教育 · 21岁本科毕业"};
        new AlertDialog.Builder(this).setTitle("选择教育发展路径").setItems(opts,(d,i)->familyCommand(()->FamilyLife.education(world,child,tracks[i]))).setNegativeButton("取消",null).show();
    }
    private void jobDialog(){
        Occupation[] kinds={Occupation.OFFICE,Occupation.TECHNICIAN,Occupation.TEACHER,Occupation.INDEPENDENT};
        String[] opts={"企业职员 · 知识至少30","技术人员 · 知识至少50","教师 · 本科或以上","自由职业者 · 沟通至少35"};
        new AlertDialog.Builder(this).setTitle("私人招聘 · 7日回复").setItems(opts,(d,i)->{
            String why=FamilyLife.jobBlock(world,world.playerId(),kinds[i]);
            if(why!=null)notice("暂不能申请",why);
            else familyCommand(()->FamilyLife.applyJob(world,kinds[i]));
        }).setNegativeButton("取消",null).show();
    }
    private String orgKind(OrgKind k){return switch(k){case GOVERNMENT->"行政机关";case PARTY->"政党";case ENTERPRISE->"企业";case INSTITUTION->"事业机构";};}
    private void organizations(){
        heading("组织名册 · "+world.organizations().size()+"个");
        for(Organization o:world.organizations().values())card(o.name(),orgKind(o.kind())+" · "+region(o.regionId()),()->{
            StringBuilder b=new StringBuilder("类型："+orgKind(o.kind())+"\n地区："+region(o.regionId())+"\n上级组织："+orgName(o.parentId())+"\n\n岗位：");
            for(Position p:world.positions().values())if(p.organizationId()==o.id()){
                Bureaucracy.Rule rule=world.rules().get(p.id());
                b.append("\n").append(p.name()).append(rule==null?"":"（"+rule.requiredRank().label+"）").append("：").append(p.occupantId()==0?"空缺":world.persons().get(p.occupantId()).name());
            }
            Economy.Producer company=world.producers().values().stream().filter(p->p.organizationId()==o.id()).findFirst().orElse(null);
            if(o.kind()==OrgKind.PARTY)new AlertDialog.Builder(this).setTitle(o.name()).setMessage(b.toString()).setPositiveButton("组织政治",(d,i)->{politicsRegion=0;selected=6;render();}).setNegativeButton("关闭",null).show();
            else if(company==null)notice(o.name(),b.toString());
            else new AlertDialog.Builder(this).setTitle(o.name()).setMessage(b.toString()).setPositiveButton("企业经营",(d,i)->companyDetail(company)).setNegativeButton("关闭",null).show();
        });
    }
    private String regionKind(RegionKind k){return switch(k){case COUNTRY->"国家";case PROVINCE->"省";case CITY->"市";case COUNTY->"县";case TOWNSHIP->"乡镇";};}
    private void regions(){
        heading("行政区划 · "+world.regions().size()+"个");
        for(Region r:world.regions().values())card("　　　　".substring(0,r.kind().ordinal())+r.name(),regionKind(r.kind())+" · 人口 "+String.format(Locale.CHINA,"%,d",r.population())+" 人",()->notice(r.name(),region(r.id())+"\n宏观人口："+r.population()+"\n重点人物："+world.persons().values().stream().filter(p->p.regionId()==r.id()).count()));
    }
    private String eventKind(EventKind k){return switch(k){case WORLD_CREATED->"世界初始化";case BIRTHDAY->"人物生日";case WEEK->"周结算";case MONTH->"月结算";case QUARTER->"季结算";case YEAR->"年结算";case PERSONAL_ACTION->"日常行动";case MILESTONE->"成长记录";case FINANCE->"财务结算";case PERSONNEL->"组织人事";case ECONOMY->"宏观经济";case GOVERNANCE->"地方治理";case POLITICS->"组织政治";case INTEGRITY->"利益与监督";case LIFE->"家庭与人生";};}
    private void logs(){
        heading("世界日志 · 最近100条");
        List<Event> all=world.events();
        for(int i=all.size()-1;i>=Math.max(0,all.size()-100);i--){Event e=all.get(i);card(e.date().toString()+" · "+eventKind(e.kind()),e.text(),null);}
    }
    private void chooseSchedule(){
        var settings=PlayGuide.settings(world);PlayGuide.Schedule[] choices=PlayGuide.Schedule.values();
        String[] labels=Arrays.stream(choices).map(x->x.label+" · "+x.detail).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("自动日程偏好").setSingleChoiceItems(labels,settings.schedule().ordinal(),(d,i)->{
            d.dismiss();PlayGuide.schedule(world,choices[i]);autoSave();render();
        }).setNegativeButton("取消",null).show();
    }
    private void advanceDialog(){
        String[] labels={"30日","90日","365日"};int[] days={30,90,365};
        new AlertDialog.Builder(this).setTitle("自动推进 · "+PlayGuide.settings(world).schedule().label).setItems(labels,(d,i)->advance(days[i])).setNeutralButton("日程偏好",(d,i)->chooseSchedule()).setNegativeButton("取消",null).show();
    }
    private void advance(int days){
        if(busy||world==null)return;
        busy=true;
        final World session=world;
        final SaveStore.Advance advance = saves.beginAdvance();
        activeAdvance = advance;
        ProgressDialog progress=new ProgressDialog(this);
        progress.setTitle("世界正在运行");progress.setMessage("逐日模拟与结算中");
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);progress.setMax(days);progress.setCancelable(false);
        progress.setButton(DialogInterface.BUTTON_NEGATIVE,"暂停",(d,i)->{});progress.show();
        progress.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v->{advance.cancel();progress.getButton(DialogInterface.BUTTON_NEGATIVE).setEnabled(false);progress.setMessage("等待本日结算完成…");});
        new Thread(()->{
            Engine.AdvanceResult result=null;String error=null;boolean saved=false;World recovery=null;
            try (advance) {
                result=new Engine(session).advancePlayable(days,advance::cancelled,i->{if(i==days||i%5==0)runOnUiThread(()->{if(!isDestroyed())progress.setProgress(i);});});
                saved=advance.saveCheckpoint(session);
                if(!saved)error="其他会话已接管自动存档";
            }catch(Exception e){error=e.getMessage()==null?"未知错误":e.getMessage();
                if(result==null)try{if(saves.exists("auto"))recovery=saves.load("auto");}catch(IOException ignored){}
            }
            final World restored=recovery;final Engine.AdvanceResult outcome=result;final String failure=error;final boolean persisted=saved;
            runOnUiThread(()->{
                busy=false;activeAdvance=null;if(isDestroyed()||isFinishing())return;
                progress.dismiss();
                if(outcome==null){world=restored;selected=0;economyRegion=0;governanceRegion=0;politicsRegion=0;render();
                    notice("模拟失败","未覆盖存档："+failure+(restored!=null?"。已恢复最近一次有效自动存档。":"。请读取已有手动存档或重建世界。"));return;}
                render();
                String message="已推进 "+outcome.advanced()+"/"+outcome.requested()+" 日。";
                if(!outcome.reason().isEmpty())message+="\n暂停提示："+outcome.reason();
                if(!persisted)message+="\n自动存档未成功："+failure;
                if(!outcome.reason().isEmpty()||!persisted)notice("时间推进结果",message);else toast(message);
            });
        },"jinghua-calendar").start();
    }
    @Override protected void onDestroy(){if(activeAdvance!=null)activeAdvance.cancel();super.onDestroy();}
    private void autoSave(){try{saves.save("auto",world);}catch(IOException e){notice("自动存档失败","当前世界仍在内存中，请尝试手动存档。");}}
    private Spinner selector(String[] labels,int selected){
        Spinner spinner=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(adapter);spinner.setSelection(selected);
        return spinner;
    }
    private void newWorldDialog(){
        LinearLayout form=column();form.setPadding(dp(20),dp(7),dp(20),0);
        EditText name=new EditText(this);name.setSingleLine(true);name.setText("沈明");name.setHint("姓名");
        EditText gender=new EditText(this);gender.setSingleLine(true);gender.setText("男");gender.setHint("性别");
        EditText age=new EditText(this);age.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);age.setText("24");
        EditText seed=new EditText(this);seed.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);seed.setText("20250101");
        Education[] ed=PersonLife.adultEducation();Background[] backgrounds=Background.values();Trait[] traits=Trait.values();
        Occupation[] jobs={Occupation.OFFICE,Occupation.TECHNICIAN,Occupation.TEACHER,Occupation.INDEPENDENT,Occupation.JOBSEEKER,Occupation.RETIRED};
        Spinner education=selector(Arrays.stream(ed).map(v->v.label).toArray(String[]::new),2);
        Spinner background=selector(Arrays.stream(backgrounds).map(v->v.label).toArray(String[]::new),0);
        Spinner trait=selector(Arrays.stream(traits).map(v->v.label).toArray(String[]::new),3);
        Spinner job=selector(Arrays.stream(jobs).map(v->v.label).toArray(String[]::new),0);
        CheckBox parents=new CheckBox(this);parents.setText("与父母同住");parents.setChecked(true);
        for(Object[] entry:new Object[][]{{"姓名",name},{"性别",gender},{"年龄（18–65）",age},{"随机种子",seed},{"最高学历",education},{"家庭背景",background},{"主要性格",trait},{"初始职业",job}}){add(form,label((String)entry[0],13,MUTED,false),0);add(form,(View)entry[1],7);}
        add(form,parents,7);
        ScrollView formScroll=new ScrollView(this);formScroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("创建世界").setMessage("津兰共和国 · 创建后将替换自动存档；三个手动槽保持不变。").setView(formScroll).setNegativeButton("取消",null).setPositiveButton("创建",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            try{
                World next=Scenario.create(Long.parseLong(seed.getText().toString().trim()),name.getText().toString(),gender.getText().toString(),Integer.parseInt(age.getText().toString().trim()),new Setup(ed[education.getSelectedItemPosition()],backgrounds[background.getSelectedItemPosition()],traits[trait.getSelectedItemPosition()],jobs[job.getSelectedItemPosition()],parents.isChecked()));
                world=next;selected=0;economyRegion=0;governanceRegion=0;politicsRegion=0;autoSave();dialog.dismiss();render();
            }catch(IllegalArgumentException ex){toast(ex.getMessage()==null?"请检查人物设定":ex.getMessage());}
        }));dialog.show();
    }
    private void slotDialog(boolean saving){
        ArrayList<String> labels=new ArrayList<>(),ids=new ArrayList<>();
        for(int i=saving?1:0;i<slots.length;i++){ids.add(slots[i]);String info="空槽";if(saves.exists(slots[i])){try{World w=saves.load(slots[i]);info=w.player().name()+" · "+w.date();}catch(IOException e){info="无法读取";}}labels.add(slotNames[i]+"  /  "+info);}
        new AlertDialog.Builder(this).setTitle(saving?"选择手动存档槽":"选择读取存档").setItems(labels.toArray(new String[0]),(d,which)->{
            String id=ids.get(which);
            if(saving){
                Runnable write=()->{try{saves.save(id,world);toast("存档完成");}catch(IOException e){notice("保存失败",e.getMessage());}};
                if(saves.exists(id))new AlertDialog.Builder(this).setTitle("覆盖此存档？").setMessage("该槽原有进度将被替换。").setNegativeButton("取消",null).setPositiveButton("覆盖",(x,y)->write.run()).show();else write.run();
            }else{
                if(!saves.exists(id)){toast("此槽为空");return;}
                Runnable read=()->{try{World loaded=saves.load(id);world=loaded;selected=0;economyRegion=0;governanceRegion=0;politicsRegion=0;autoSave();render();}catch(IOException e){notice("读取失败","存档未被覆盖："+e.getMessage());}};
                if(world!=null || (!id.equals("auto") && saves.exists("auto")))new AlertDialog.Builder(this).setTitle("读取此存档？").setMessage("读取后将切换世界并替换自动存档。").setNegativeButton("取消",null).setPositiveButton("读取",(x,y)->read.run()).show();else read.run();
            }
        }).setNegativeButton("取消",null).show();
    }
}
