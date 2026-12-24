package game.jinghua.core;

import java.time.LocalDate;
import java.util.*;
import static game.jinghua.core.World.*;

/** Player-facing projections of authoritative systems; no rewards or artificial state changes. */
public final class PlayGuide {
    private PlayGuide(){}
    public enum Page { HOME, PEOPLE, FINANCE, PERSONNEL, ECONOMY, GOVERNANCE, POLITICS, INTEGRITY, FAMILY, ORGANIZATIONS, REGIONS, LOG }
    public enum Path {
        BALANCED("均衡人生"), PUBLIC_SERVICE("公共事业"), WEALTH("经济独立"), FAMILY("家庭生活");
        public final String label; Path(String label){this.label=label;}
    }
    public enum Schedule {
        ORIGINAL("自由日程","沿用角色性格与自主日常安排"),
        EARNINGS("工作优先","工作日优先工作，精力不足仍休息"),
        LEARNING("学习优先","工作与进修交替，保留非工作日学习"),
        RELATIONSHIPS("关系优先","保留工作，优先家庭或社交活动");
        public final String label,detail; Schedule(String label,String detail){this.label=label;this.detail=detail;}
    }
    public record Settings(Path path,boolean tutorialVisible,boolean pauseImportant,Schedule schedule){
        public Settings(Path path,boolean tutorialVisible,boolean pauseImportant){this(path,tutorialVisible,pauseImportant,Schedule.ORIGINAL);}
    }
    public record Goal(String title,String detail,long current,long target,Page page){
        public boolean achieved(){return current>=target;}
        public int percent(){return (int)Math.round(100.0*Math.max(0,Math.min(current,target))/target);}
    }
    public enum Priority { URGENT, ACTION, WAITING }
    public record Notice(String key,Priority priority,String title,String detail,LocalDate due,Page page){}
    public static Settings defaults(){return new Settings(Path.BALANCED,true,true);}
    public static Settings settings(World w){return w.guide;}
    public static void configure(World w,Path path,boolean tutorial,boolean pause){
        w.guide=new Settings(Objects.requireNonNull(path),tutorial,pause,w.guide.schedule());
    }
    public static void schedule(World w,Schedule schedule){
        var old=w.guide;w.guide=new Settings(old.path(),old.tutorialVisible(),old.pauseImportant(),Objects.requireNonNull(schedule));
    }
    static void validate(World w){if(w.guide==null||w.guide.path()==null||w.guide.schedule()==null)throw new IllegalStateException("无效成长指南配置");}
    private static List<Goal> goalList(Goal... entries){return Collections.unmodifiableList(Arrays.asList(entries));}
    public static List<Goal> tutorial(World w){
        var p=w.profile(w.playerId());
        return goalList(new Goal("安排一天","工作、学习、休息等都会推进世界一天。",w.date().toEpochDay()-Scenario.START.toEpochDay(),1,Page.HOME),
            new Goal("积累能力","尝试学习或锻炼，每次消耗一天。",p.studyDays()+p.exerciseDays(),1,Page.HOME),
            new Goal("建立互动","与其他人物社交或与家人相处。",p.socialDays()+p.familyDays(),1,Page.PEOPLE),
            new Goal("经历月度结算","工资、家庭账目与宏观经济按月结算。",Math.max(0,java.time.temporal.ChronoUnit.MONTHS.between(Scenario.START,w.date())),1,Page.FINANCE));
    }
    public static List<Goal> goals(World w){
        long id=w.playerId();var p=w.profile(id);var c=w.cadres.get(id);
        long worth=Finance.netWorth(w,id);
        return switch(w.guide.path()){
            case BALANCED->goalList(new Goal("个人能力","知识、行政、沟通合计达到180。",p.knowledge()+p.administration()+p.communication(),180,Page.PEOPLE),
                new Goal("经济缓冲","个人净资产达到3万元。",worth,3_000_000,Page.FINANCE),
                new Goal("稳定身心","保持健康至少75。该目标会随状态变化。",p.health(),75,Page.FAMILY),
                new Goal("积极融入","累计10天社交或家庭活动。",p.socialDays()+p.familyDays(),10,Page.PEOPLE));
            case PUBLIC_SERVICE->goalList(new Goal("走上岗位","获得一项正式组织任职。",Bureaucracy.currentPosition(w,id)!=0?1:0,1,Page.PERSONNEL),
                new Goal("积累任职经历","累计任职365天。",c.serviceDays(),365,Page.PERSONNEL),
                new Goal("行政能力","行政能力达到65。",p.administration(),65,Page.PEOPLE),
                new Goal("完成公共事务","累计完成3项岗位任务。",w.taskHistory.stream().filter(t->t.assignee()==id&&t.status()==Bureaucracy.TaskStatus.COMPLETED).count(),3,Page.PERSONNEL));
            case WEALTH->goalList(new Goal("储备应急现金","个人现金达到2万元。",Finance.cash(w,id),2_000_000,Page.FINANCE),
                new Goal("第一桶金","个人净资产达到10万元。",worth,10_000_000,Page.FINANCE),
                new Goal("清理欠款","将贷款与欠费清零。",Finance.liabilities(w,id)==0?1:0,1,Page.FINANCE),
                new Goal("提升职业能力","知识达到65。",p.knowledge(),65,Page.PEOPLE));
            case FAMILY->goalList(new Goal("维护家庭联系","累计30天家庭活动。",p.familyDays(),30,Page.HOME),
                new Goal("个人经济保障","个人净资产达到5万元。",worth,5_000_000,Page.FINANCE),
                new Goal("照顾自己","健康至少80。",p.health(),80,Page.FAMILY),
                new Goal("维系社会关系","累计20天社交。",p.socialDays(),20,Page.PEOPLE));
        };
    }
    private static Priority deadline(World w,LocalDate due,int days){return !due.isAfter(w.date().plusDays(days))?Priority.URGENT:Priority.ACTION;}
    public static List<Notice> notices(World w){
        long id=w.playerId();var out=new ArrayList<Notice>();var p=w.profile(id);
        var duty=Integrity.duty(w,id);
        if(duty!=null&&duty.due()!=null)out.add(new Notice("disclosure:"+duty.positionId()+":"+duty.due(),deadline(w,duty.due(),7),"公职利益申报","按规定提交个人及同住家庭利益申报。",duty.due(),Page.INTEGRITY));
        var inquiry=Integrity.openCase(w,id);
        if(inquiry!=null)out.add(new Notice("case:"+inquiry.id(),Priority.URGENT,"正在接受事实核查","查看核查进度及可能的任用限制。",inquiry.deadline(),Page.INTEGRITY));
        for(var r:w.referrals.values())if(r.status()==Integrity.ReferralStatus.PENDING){
            if(Integrity.reviewBlock(w,id,r)==null)out.add(new Notice("review:"+r.id(),Priority.URGENT,"待独立审核",r.kind().label+"已达到审核日期。",r.due(),Page.INTEGRITY));
            else if(r.actor()==id)out.add(new Notice("referral:"+r.id(),Priority.WAITING,"等待独立审核",r.kind().label,r.due(),Page.INTEGRITY));
        }
        for(var t:w.tasks.values())if(t.assignee()==id&&t.status()==Bureaucracy.TaskStatus.OPEN)
            out.add(new Notice("task:"+t.id(),deadline(w,t.due(),5),t.title(),"工作进度 "+t.progress()+"/"+t.required(),t.due(),Page.PERSONNEL));
        var app=Bureaucracy.pending(w);
        if(app!=null){var o=w.openings.get(app.openingId());out.add(new Notice("application:"+app.id(),Priority.WAITING,"等待组织选拔",w.positions.get(o.positionId()).name(),o.deadline(),Page.PERSONNEL));}
        if(app==null&&w.guide.path()==Path.PUBLIC_SERVICE){
            var eligible=Bureaucracy.activeOpenings(w).stream().filter(o->w.date().isBefore(o.deadline())&&Bureaucracy.eligibility(w,id,o)==null)
                .filter(o->Bureaucracy.currentPosition(w,id)==0||w.rules.get(o.positionId()).requiredRank().ordinal()>w.cadres.get(id).grade().ordinal())
                .sorted(Comparator.comparing(Bureaucracy.Opening::deadline).thenComparingLong(Bureaucracy.Opening::id)).collect(java.util.stream.Collectors.toList());
            if(!eligible.isEmpty()){
                var o=eligible.get(0);
                out.add(new Notice("opening:"+o.id(),deadline(w,o.deadline(),7),"可报名组织选拔",eligible.size()+" 个符合条件的入职或晋升岗位；最早报名截止见日期。",o.deadline(),Page.PERSONNEL));
            }
        }
        var job=FamilyLife.pendingJob(w,id);if(job!=null)out.add(new Notice("job:"+job.id(),Priority.WAITING,"等待私人招聘",job.occupation().label,job.due(),Page.FAMILY));
        var political=Politics.pending(w,id);if(political!=null)out.add(new Notice("membership:"+political.id(),Priority.WAITING,"等待组织成员审核","申请由组织审核。",political.due(),Page.POLITICS));
        for(var m:w.politicalMeetings.values())if(Politics.voteBlock(w,id,m)==null)
            out.add(new Notice("vote:"+m.id(),Priority.URGENT,"待参与组织表决",m.agenda().label,m.deadline(),Page.POLITICS));
        long district=Governance.jurisdiction(w,id);
        if(Governance.mayApprove(w,id,district)){
            var b=Governance.pendingBudget(w,district);
            if(b!=null)out.add(new Notice("budget:"+b.id(),Priority.URGENT,"待处理预算方案","审批或按利益冲突规则移交。",null,Page.GOVERNANCE));
            for(var project:w.projects.values())if(project.sponsor()==district&&project.status()==Governance.ProjectStatus.PROPOSED)
                out.add(new Notice("project:"+project.id(),Priority.URGENT,"待处理政务项目",project.type().label,null,Page.GOVERNANCE));
        }
        for(var i:w.illnesses.values())if(i.recovered()==null&&i.treated()==null&&(i.person()==id||w.persons.get(i.person()).householdId()==w.player().householdId()))
            out.add(new Notice("illness:"+i.id(),Priority.URGENT,w.persons.get(i.person()).name()+"需要就医","本人或同住家庭成员健康事件。",i.due(),Page.FAMILY));
        var pregnancy=FamilyLife.pregnancy(w,id);
        if(pregnancy!=null)out.add(new Notice("pregnancy:"+pregnancy.id(),deadline(w,pregnancy.due(),14),"家庭新成员预计到来","提前了解家庭支出与安排。",pregnancy.due(),Page.FAMILY));
        for(var child:FamilyLife.children(w,id))if(FamilyLife.educationBlock(w,child.id(),FamilyLife.SchoolTrack.GENERAL)==null)
            out.add(new Notice("education:"+child.id(),Priority.ACTION,"子女教育选择",child.name()+" · 当前年龄 "+child.age(w.date())+"岁，可调整教育路径。",child.birth().plusYears(18),Page.FAMILY));
        if(w.accounts.get(w.player().householdId()).arrears()>0)out.add(new Notice("household-arrears",Priority.URGENT,"共同家庭账户存在欠费","家庭债务与个人欠款分别核算；可查看家庭储备及划转。",null,Page.FINANCE));
        if(w.accounts.get(id).arrears()>0)out.add(new Notice("arrears",Priority.URGENT,"存在欠费","查看现金与欠费情况。",null,Page.FINANCE));
        if(p.health()<45)out.add(new Notice("health",Priority.URGENT,"健康状态偏低","考虑休息或处理健康事件。",null,Page.HOME));
        if(p.energy()<25)out.add(new Notice("energy",Priority.ACTION,"精力不足","安排休息，避免过度消耗。",null,Page.HOME));
        out.sort(Comparator.comparing(Notice::priority).thenComparing(n->n.due()==null?LocalDate.MAX:n.due()).thenComparing(Notice::key));
        return Collections.unmodifiableList(out);
    }
    static Set<String> urgentKeys(World w){
        Set<String> keys=new HashSet<>();for(var n:notices(w))if(n.priority()==Priority.URGENT)keys.add(n.key());return keys;
    }
    /** Important outcomes, not regular monthly reports or routine daily actions. */
    public static boolean importantEvent(World w,Event e){
        if(e.subjectId()!=w.playerId())return false;
        String s=e.text();
        return switch(e.kind()){
            case PERSONNEL->s.startsWith("选拔结果")||s.contains("获任 ")||s.contains("；离开 ");
            case INTEGRITY->s.startsWith("利益申报逾期")||s.startsWith("调查结束")||s.startsWith("独立审核完成");
            case POLITICS->s.startsWith("组织成员申请通过")||s.startsWith("组织成员申请未通过")||s.contains("组织建议通过")||s.contains("未获过半赞成");
            case GOVERNANCE->s.contains("获批")||s.contains("未获批准")||s.contains("已建成");
            case LIFE->s.startsWith("家庭新成员")||s.contains("成长阶段更新")||s.startsWith("达到退休年龄")||s.startsWith("私人招聘通过")||s.startsWith("私人招聘未通过");
            default->false;
        };
    }
    public static List<Event> recentImportant(World w,int limit){
        if(limit<0)throw new IllegalArgumentException("数量不得为负");
        var result=new ArrayList<Event>();
        for(int i=w.events.size()-1;i>=0&&result.size()<limit;i--){var e=w.events.get(i);if(importantEvent(w,e))result.add(e);}
        return Collections.unmodifiableList(result);
    }
}
