package game.jinghua.core;

import java.time.LocalDate;
import java.util.*;
import static game.jinghua.core.World.*;
import static game.jinghua.core.Bureaucracy.*;

/** Local fiscal and administrative decisions. Actual post determines authority, never wealth or personal grade. */
public final class Governance {
    private Governance(){}
    public enum Category {SERVICE("公共服务"), WELFARE("民生保障"), INFRA("基础设施"), INDUSTRY("产业扶持");
        public final String label;Category(String label){this.label=label;}
    }
    public record Spec(int scale,int service,int welfare,int infrastructure,int industry){
        public Spec{
            if(scale<75||scale>120||service<20||welfare<10||infrastructure<5||industry<5||
                service>75||welfare>65||infrastructure>65||industry>65||service+welfare+infrastructure+industry!=100)
                throw new IllegalArgumentException("预算规模75–120%，公共服务至少20%、民生至少10%、基建及产业各至少5%，分项须合计100%");
        }
        public int share(Category c){return switch(c){case SERVICE->service;case WELFARE->welfare;case INFRA->infrastructure;case INDUSTRY->industry;};}
    }
    public enum Preset {
        BALANCED("均衡发展",new Spec(100,50,30,12,8)), LIVELIHOOD("民生优先",new Spec(105,55,30,8,7)),
        INFRASTRUCTURE("基建优先",new Spec(110,40,20,30,10)), INDUSTRIAL("产业扶持",new Spec(105,40,20,10,30)),
        AUSTERITY("财政整顿",new Spec(80,55,30,8,7));
        public final String label;public final Spec spec;Preset(String label,Spec spec){this.label=label;this.spec=spec;}
    }
    public enum Decision {PENDING,APPROVED,REJECTED,WITHDRAWN}
    public enum ProjectStatus {PROPOSED,ACTIVE,COMPLETED,REJECTED,CANCELLED}
    public enum ProjectType {
        SCHOOL("学校及教育设施",Category.SERVICE,30_00,4,40),
        CLINIC("基层医疗网络",Category.SERVICE,35_00,4,42),
        WELFARE("社会保障服务",Category.WELFARE,25_00,3,30),
        TRANSPORT("道路与公共交通",Category.INFRA,60_00,6,60),
        INDUSTRY("产业园及企业服务",Category.INDUSTRY,45_00,5,52);
        public final String label;public final Category category;final long perPerson;public final int months;final int work;
        ProjectType(String label,Category category,long price,int months,int work){this.label=label;this.category=category;perPerson=price;this.months=months;this.work=work;}
    }
    public record State(long regionId,int education,int health,int welfare,int infrastructure,int business,int satisfaction,int performance){}
    public record BudgetOrder(long id,long regionId,long authorId,LocalDate submitted,Spec spec,Decision status,
                              long decidedBy,LocalDate decided,LocalDate effectiveMonth,String reason){}
    public record Project(long id,long sponsor,long target,long authorId,ProjectType type,LocalDate submitted,ProjectStatus status,
                          long decidedBy,LocalDate decided,LocalDate closed,long cost,long funded,int requiredWork,int work,String reason){}
    public record Funding(long projectId,long regionId,LocalDate month,long amount){}
    public record Spend(long regionId,LocalDate month,int days,long base,Spec spec,long service,long welfare,long infrastructure,long industry,
                        long projectFunding){
        public long operations(){return service+welfare;}
        public long investment(){return infrastructure+industry;}
        public long total(){return operations()+investment();}
        public long amount(Category c){return switch(c){case SERVICE->service;case WELFARE->welfare;case INFRA->infrastructure;case INDUSTRY->industry;};}
    }
    public record Review(long regionId,LocalDate month,int days,int education,int health,int welfare,int infrastructure,
                         int business,int satisfaction,int performance,int completed){}
    private static int clamp(int v,int min,int max){return Math.max(min,Math.min(max,v));}
    private static long ratio(long n,long a,long b){if(b<=0)throw new IllegalArgumentException("比例分母无效");return n/b*a+n%b*a/b;}
    private static boolean inJurisdiction(World w,long region,long target){Region t=w.regions.get(target);return t!=null&&(target==region||t.parentId()==region);}
    public static long jurisdiction(World w,long person){
        long position=Bureaucracy.currentPosition(w,person);
        if(!w.rules.containsKey(position))return 0;
        return w.organizations.get(w.positions.get(position).organizationId()).regionId();
    }
    public static Role role(World w,long person){
        Rule rule=w.rules.get(Bureaucracy.currentPosition(w,person));return rule==null?null:rule.role();
    }
    public static boolean mayBudget(World w,long person,long region){return jurisdiction(w,person)==region&&region!=0&&role(w,person)!=Role.STAFF;}
    public static boolean mayApprove(World w,long person,long region){return jurisdiction(w,person)==region&&region!=0&&role(w,person)==Role.CHIEF;}
    public static boolean mayProject(World w,long person,long sponsor,long target){
        return sponsor!=0&&jurisdiction(w,person)==sponsor&&inJurisdiction(w,sponsor,target)&&(role(w,person)!=Role.STAFF||target==sponsor);
    }
    public static long chief(World w,long region){
        for(Position p:w.positions.values()){
            Rule r=w.rules.get(p.id());
            if(r!=null&&r.role()==Role.CHIEF&&w.organizations.get(p.organizationId()).regionId()==region)return p.occupantId();
        }return 0;
    }
    static void initialize(World w){
        w.governanceStarted=w.date();w.governanceFocus=0;
        for(Region r:w.regions.values()){
            Random rng=new Random(w.seed()^r.id()*0x9e3779b97f4a7c15L);
            w.governance.put(r.id(),new State(r.id(),5300+rng.nextInt(1601),5300+rng.nextInt(1601),5100+rng.nextInt(1601),
                5200+rng.nextInt(1601),5200+rng.nextInt(1601),5900+rng.nextInt(1101),60));
        }
    }
    public static Spec plan(World w,long region,LocalDate month){
        Spec spec=Preset.BALANCED.spec;LocalDate best=LocalDate.MIN;long orderId=0;
        for(BudgetOrder o:w.budgetOrders.values())if(o.regionId()==region&&o.status()==Decision.APPROVED&&!o.effectiveMonth().isAfter(month)&&
            (o.effectiveMonth().isAfter(best)||o.effectiveMonth().equals(best)&&o.id()>orderId)){
            spec=o.spec();best=o.effectiveMonth();orderId=o.id();
        }return spec;
    }
    public static BudgetOrder pendingBudget(World w,long region){
        for(BudgetOrder o:w.budgetOrders.values())if(o.regionId()==region&&o.status()==Decision.PENDING)return o;return null;
    }
    private static int projectCount(World w,long region,boolean includePending){
        return (int)w.projects.values().stream().filter(p->p.sponsor()==region&&(p.status()==ProjectStatus.ACTIVE||includePending&&p.status()==ProjectStatus.PROPOSED)).count();
    }
    private static boolean duplicateProject(World w,long sponsor,long target,ProjectType type){
        return w.projects.values().stream().anyMatch(p->p.sponsor()==sponsor&&p.target()==target&&p.type()==type&&(p.status()==ProjectStatus.ACTIVE||p.status()==ProjectStatus.PROPOSED));
    }
    public static String budgetBlock(World w,long actor,long region,Spec spec){
        if(!mayBudget(w,actor,region))return "只有本级副职或正职可拟定预算";
        if(spec==null)return "预算无效";
        if(pendingBudget(w,region)!=null)return "本级已有待审预算";
        // Limit approved revisions for the same effective month.
        LocalDate effective=w.date().withDayOfMonth(1).plusMonths(1);
        if(w.budgetOrders.values().stream().anyMatch(o->o.regionId()==region&&o.status()==Decision.APPROVED&&o.effectiveMonth().equals(effective)))
            return "下月预算已审批，下一周期才可再次调整";
        return null;
    }
    public static void submitBudget(World w,long region,Spec spec){submitBudget(w,w.playerId(),region,spec);w.validate();}
    private static void submitBudget(World w,long actor,long region,Spec spec){
        String why=budgetBlock(w,actor,region,spec);if(why!=null)throw new IllegalArgumentException(why);
        long id=w.allocate();
        BudgetOrder order=new BudgetOrder(id,region,actor,w.date(),spec,Decision.PENDING,0,null,null,"待正职审批");
        w.budgetOrders.put(id,order);
        if(mayApprove(w,actor,region)){
            if(Integrity.budgetConflicts(w,actor,region,spec).isEmpty())decideBudget(w,actor,id,true,"本级正职审批");
            else Integrity.recuse(w,actor,Integrity.ReferralKind.BUDGET,id);
        }
        else if(actor==w.playerId())w.log(EventKind.GOVERNANCE,actor,"已提交 "+w.regions.get(region).name()+" 下月预算方案。");
    }
    public static void decideBudget(World w,long orderId,boolean approve){decideBudget(w,w.playerId(),orderId,approve,approve?"本级正职批准":"本级正职驳回");w.validate();}
    private static void decideBudget(World w,long actor,long orderId,boolean approve,String reason){
        BudgetOrder o=w.budgetOrders.get(orderId);
        if(o==null||o.status()!=Decision.PENDING||!mayApprove(w,actor,o.regionId()))throw new IllegalArgumentException("无本级审批权限或预算已处理");
        if(Integrity.referral(w,Integrity.ReferralKind.BUDGET,orderId)!=null||!Integrity.budgetConflicts(w,actor,o.regionId(),o.spec()).isEmpty())throw new IllegalArgumentException("存在利益关联或已移交，请申请回避");
        applyBudgetDecision(w,o,actor,approve,reason);
    }
    private static void applyBudgetDecision(World w,BudgetOrder o,long actor,boolean approve,String reason){
        w.budgetOrders.put(o.id(),new BudgetOrder(o.id(),o.regionId(),o.authorId(),o.submitted(),o.spec(),approve?Decision.APPROVED:Decision.REJECTED,
            actor,w.date(),approve?w.date().withDayOfMonth(1).plusMonths(1):null,reason));
        if(o.authorId()==w.playerId()||actor==w.playerId())w.log(EventKind.GOVERNANCE,w.playerId(),"预算方案"+(approve?"获批，下一完整月份生效。":"未获批准。"));
    }
    public static String projectBlock(World w,long actor,long sponsor,long target,ProjectType type){
        if(type==null||!mayProject(w,actor,sponsor,target))return "无对应项目提案权限";
        if(projectCount(w,sponsor,true)>=3)return "本级已有3个在办或待审项目";
        if(duplicateProject(w,sponsor,target,type))return "同类项目已在办理";
        return null;
    }
    public static void propose(World w,long sponsor,long target,ProjectType type){propose(w,w.playerId(),sponsor,target,type);w.validate();}
    private static void propose(World w,long actor,long sponsor,long target,ProjectType type){
        String why=projectBlock(w,actor,sponsor,target,type);if(why!=null)throw new IllegalArgumentException(why);
        long id=w.allocate(),cost=Economy.indexedCost(w,target,w.regions.get(target).population()*type.perPerson);
        Project p=new Project(id,sponsor,target,actor,type,w.date(),ProjectStatus.PROPOSED,0,null,null,cost,0,type.work,0,"等待正职审批");
        w.projects.put(id,p);
        if(actor==w.playerId())w.log(EventKind.GOVERNANCE,actor,"提交项目："+type.label+"（"+w.regions.get(target).name()+"）。");
    }
    public static void decideProject(World w,long id,boolean approve){decideProject(w,w.playerId(),id,approve,approve?"本级正职批准":"本级正职驳回");w.validate();}
    private static void decideProject(World w,long actor,long id,boolean approve,String reason){
        Project p=w.projects.get(id);
        if(p==null||p.status()!=ProjectStatus.PROPOSED||!mayApprove(w,actor,p.sponsor()))throw new IllegalArgumentException("无本级审批权限或项目已处理");
        if(Integrity.referral(w,Integrity.ReferralKind.PROJECT,id)!=null||!Integrity.projectConflicts(w,actor,p).isEmpty())throw new IllegalArgumentException("存在利益关联或已移交，请申请回避");
        if(approve&&projectCount(w,p.sponsor(),false)>=2)throw new IllegalArgumentException("本级最多同时执行2项公共项目");
        applyProjectDecision(w,p,actor,approve,reason);
    }
    private static void applyProjectDecision(World w,Project p,long actor,boolean approve,String reason){
        w.projects.put(p.id(),new Project(p.id(),p.sponsor(),p.target(),p.authorId(),p.type(),p.submitted(),approve?ProjectStatus.ACTIVE:ProjectStatus.REJECTED,
            actor,w.date(),approve?null:w.date(),p.cost(),0,p.requiredWork(),0,reason));
        if(actor==w.playerId()||p.authorId()==w.playerId())w.log(EventKind.GOVERNANCE,w.playerId(),p.type().label+(approve?"获批，进入拨款和执行阶段。":"未获批准。"));
    }
    public static void cancel(World w,long id){
        Project p=w.projects.get(id);long actor=w.playerId();
        if(p==null||p.status()!=ProjectStatus.ACTIVE||!mayApprove(w,actor,p.sponsor()))throw new IllegalArgumentException("只有本级正职可终止在办项目");
        if(!Integrity.projectConflicts(w,actor,p).isEmpty())throw new IllegalArgumentException("存在直接利益关联，不能自行终止项目");
        w.projects.put(id,new Project(p.id(),p.sponsor(),p.target(),p.authorId(),p.type(),p.submitted(),ProjectStatus.CANCELLED,p.decidedBy(),p.decided(),w.date(),p.cost(),p.funded(),p.requiredWork(),p.work(),"项目终止；既有支出不退回"));
        if(w.governanceFocus==id)w.governanceFocus=0;w.log(EventKind.GOVERNANCE,actor,"终止 "+p.type().label+"；已拨款保留历史账目。");w.validate();
    }
    public static boolean canWork(World w,long actor,Project p){return p!=null&&p.status()==ProjectStatus.ACTIVE&&jurisdiction(w,actor)==p.sponsor()&&Integrity.projectConflicts(w,actor,p).isEmpty();}
    public static void focus(World w,long id){
        if(id!=0&&!canWork(w,w.playerId(),w.projects.get(id)))throw new IllegalArgumentException("不能执行辖区外或未批准的项目");
        w.governanceFocus=id;w.validate();
    }
    static void day(World w){
        for(Person p:w.persons.values()){
            long id=p.id();if(w.profile(id).lastAction()!=PersonLife.Action.WORK)continue;
            long region=jurisdiction(w,id);if(region==0)continue;
            Project target=id==w.playerId()&&w.governanceFocus!=0?w.projects.get(w.governanceFocus):null;
            if(!canWork(w,id,target)||target.work()>=target.requiredWork()){
                target=w.projects.values().stream().filter(q->canWork(w,id,q)&&q.work()<q.requiredWork()).findFirst().orElse(null);
            }
            if(target!=null){
                int units=1+w.profile(id).administration()/35;
                w.projects.put(target.id(),new Project(target.id(),target.sponsor(),target.target(),target.authorId(),target.type(),target.submitted(),target.status(),
                    target.decidedBy(),target.decided(),target.closed(),target.cost(),target.funded(),target.requiredWork(),Math.min(target.requiredWork(),target.work()+units),target.reason()));
            }
        }
    }
    /** Invoked by treasury settlement, so funded projects are part of the already authorized spending, never extra money. */
    static Spend allocate(World w,long region,LocalDate month,int days,int total,long base,boolean debtStress){
        Spec spec=plan(w,region,month);long spending=ratio(base,spec.scale(),100);
        long service=ratio(spending,spec.service(),100),welfare=ratio(spending,spec.welfare(),100),infra=ratio(spending,spec.infrastructure(),100);
        long industry=spending-service-welfare-infra;
        if(debtStress){infra=ratio(infra,85,100);industry=ratio(industry,85,100);}
        long[] amounts={service,welfare,infra,industry};long[] capacity=new long[4];
        for(int i=0;i<4;i++)capacity[i]=ratio(amounts[i],65,100);
        long funded=0;
        for(Project p:new ArrayList<>(w.projects.values())){
            if(p.sponsor()!=region||p.status()!=ProjectStatus.ACTIVE||p.funded()>=p.cost())continue;
            LocalDate start=p.decided().isAfter(month)?p.decided():month;
            if(w.governanceStarted.isAfter(start))start=w.governanceStarted;
            long activeDays=Math.min(days,Math.max(0,month.plusMonths(1).toEpochDay()-start.toEpochDay()));
            long installment=ratio((p.cost()+p.type().months-1)/p.type().months,activeDays,total);
            int category=p.type().category.ordinal();long amount=Math.min(Math.min(p.cost()-p.funded(),installment),capacity[category]);
            if(amount<=0)continue;
            capacity[category]-=amount;funded+=amount;
            w.projects.put(p.id(),new Project(p.id(),p.sponsor(),p.target(),p.authorId(),p.type(),p.submitted(),p.status(),p.decidedBy(),p.decided(),p.closed(),p.cost(),p.funded()+amount,p.requiredWork(),p.work(),p.reason()));
            w.projectFunding.add(new Funding(p.id(),region,month,amount));
        }
        Spend result=new Spend(region,month,days,base,spec,service,welfare,infra,industry,funded);
        w.governanceSpending.add(result);return result;
    }
    public static Spend lastSpend(World w,long region){
        for(int i=w.governanceSpending.size()-1;i>=0;i--){Spend s=w.governanceSpending.get(i);if(s.regionId()==region)return s;}return null;
    }
    public static List<Review> reviews(World w,long region,int limit){
        List<Review> list=new ArrayList<>();for(int i=w.governanceReviews.size()-1;i>=0&&list.size()<limit;i--){Review r=w.governanceReviews.get(i);if(r.regionId()==region)list.add(r);}return list;
    }
    private static int metric(int value,long actual,long base,int active,int total){
        long coverage=base==0?10000:ratio(actual,10000,base);
        int delta=clamp((int)((coverage-10000)/70)-(value-6000)/220,-120,120);
        return clamp(value+delta*active/total,0,10000);
    }
    private static int performance(State old,State now,int completed,Economy.Snapshot s,Economy.FiscalReport fiscal){
        int mean=(now.education()+now.health()+now.welfare()+now.infrastructure()+now.business()+now.satisfaction())/6;
        int before=(old.education()+old.health()+old.welfare()+old.infrastructure()+old.business()+old.satisfaction())/6;
        int bonus=clamp((mean-before)/8,-8,8)+Math.min(8,completed*4);
        int debtPenalty=fiscal.borrowing()>0?4:0;
        return clamp((int)(mean/100.0+(8-s.unemployment())*.8)+bonus-debtPenalty,0,100);
    }
    static void month(World w){
        LocalDate month=w.date().minusMonths(1).withDayOfMonth(1);
        LocalDate activeStart=w.governanceStarted.isAfter(month)?w.governanceStarted:month;
        int active=(int)Math.max(0,w.date().toEpochDay()-activeStart.toEpochDay());
        if(active==0)return;
        Map<Long,State> old=new LinkedHashMap<>(w.governance);
        Map<Long,Integer> complete=new HashMap<>();
        for(State prev:old.values()){
            long region=prev.regionId();Spend s=lastSpend(w,region);if(s==null||!s.month().equals(month))continue;
            int used=Math.min(active,s.days()),total=month.lengthOfMonth();
            int education=metric(prev.education(),s.service(),ratio(s.base(),50,100),used,total);
            int health=metric(prev.health(),s.service(),ratio(s.base(),50,100),used,total);
            int welfare=metric(prev.welfare(),s.welfare(),ratio(s.base(),30,100),used,total);
            int infra=metric(prev.infrastructure(),s.infrastructure(),ratio(s.base(),12,100),used,total);
            int business=metric(prev.business(),s.industry(),ratio(s.base(),8,100),used,total);
            Economy.Snapshot econ=Economy.report(w,region);
            Economy.FiscalReport fiscal=Economy.lastFiscal(w,region);
            int mean=(education+health+welfare+infra+business)/5;
            int target=clamp(6500+(mean-6000)/2-(int)((econ.unemployment()-7)*75)-(fiscal.borrowing()>0?250:0),2000,9500);
            int satisfaction=clamp(prev.satisfaction()+(target-prev.satisfaction())*used/(5*total),0,10000);
            w.governance.put(region,new State(region,education,health,welfare,infra,business,satisfaction,prev.performance()));
        }
        for(Project p:new ArrayList<>(w.projects.values())){
            if(p.status()!=ProjectStatus.ACTIVE||p.funded()!=p.cost()||p.work()<p.requiredWork())continue;
            State a=w.governance.get(p.target());
            int edu=a.education(),health=a.health(),welfare=a.welfare(),infra=a.infrastructure(),business=a.business();
            // The completed public investment improves its designated service exactly once.
            int improvement=240;
            switch(p.type()){
                case SCHOOL->edu=clamp(edu+improvement,0,10000);case CLINIC->health=clamp(health+improvement,0,10000);
                case WELFARE->welfare=clamp(welfare+improvement,0,10000);case TRANSPORT->infra=clamp(infra+improvement,0,10000);
                case INDUSTRY->business=clamp(business+improvement,0,10000);
            }
            w.governance.put(p.target(),new State(a.regionId(),edu,health,welfare,infra,business,clamp(a.satisfaction()+80,0,10000),a.performance()));
            w.projects.put(p.id(),new Project(p.id(),p.sponsor(),p.target(),p.authorId(),p.type(),p.submitted(),ProjectStatus.COMPLETED,p.decidedBy(),p.decided(),w.date(),
                 p.cost(),p.funded(),p.requiredWork(),p.work(),"资金与实施任务均已完成"));
            complete.merge(p.sponsor(),1,Integer::sum);
            if(w.governanceFocus==p.id())w.governanceFocus=0;
            if(p.authorId()==w.playerId()||jurisdiction(w,w.playerId())==p.sponsor())w.log(EventKind.GOVERNANCE,w.playerId(),p.type().label+"已建成，公共指标改善。");
        }
        for(State state:new ArrayList<>(w.governance.values())){
            long region=state.regionId();Spend s=lastSpend(w,region);
            if(s==null||!s.month().equals(month))continue;
            int completed=complete.getOrDefault(region,0);
            int score=performance(old.get(region),state,completed,Economy.report(w,region),Economy.lastFiscal(w,region));
            State result=new State(region,state.education(),state.health(),state.welfare(),state.infrastructure(),state.business(),state.satisfaction(),score);
            w.governance.put(region,result);
            w.governanceReviews.add(new Review(region,month,Math.min(active,s.days()),result.education(),result.health(),result.welfare(),result.infrastructure(),result.business(),result.satisfaction(),score,completed));
        }
        long playerRegion=jurisdiction(w,w.playerId());
        if(playerRegion!=0)w.log(EventKind.GOVERNANCE,w.playerId(),"地方治理月报："+w.regions.get(playerRegion).name()+"，治理评价 "+w.governance.get(playerRegion).performance()+"分。");
    }
    static int performance(World w,long person){
        State s=w.governance.get(jurisdiction(w,person));return s==null?60:s.performance();
    }
    private static int localIndex(World w,long region,boolean business){
        int weight=5;long sum=0,total=0;
        for(Region r=w.regions.get(region);r!=null;r=w.regions.get(r.parentId())){
            State s=w.governance.get(r.id());if(s!=null){
                sum+=(long)(business?(s.infrastructure()+s.business())/2:(s.welfare()+s.satisfaction())/2)*weight;total+=weight;
            }weight=Math.max(1,weight-1);
        }return total==0?6000:(int)(sum/total);
    }
    static int demandEffect(World w,long leaf){return clamp((localIndex(w,leaf,false)-6000)/85,-45,45);}
    static int businessEffect(World w,long leaf){return clamp((localIndex(w,leaf,true)-6000)/20,-200,200);}
    static int productivityEffect(World w,long leaf){return clamp((localIndex(w,leaf,true)-6000)/200,-9,20);}
    private static boolean stressful(World w,long region){
        Economy.FiscalReport f=Economy.lastFiscal(w,region);
        return f!=null&&(f.borrowing()>0||w.treasuries.get(region).debt()>Math.max(1,f.tax())*48L);
    }
    private static ProjectType priority(State s){
        int[] v={s.education(),s.health(),s.welfare(),s.infrastructure(),s.business()};
        int min=0;for(int i=1;i<v.length;i++)if(v[i]<v[min])min=i;
        return ProjectType.values()[min];
    }
    public static List<String> issues(World w,long region){
        State s=w.governance.get(region);Economy.Snapshot e=Economy.report(w,region);List<String> list=new ArrayList<>();
        if(e.unemployment()>9)list.add("就业压力较大，需要改善企业经营条件");
        if(stressful(w,region))list.add("国库债务压力较高，应慎重扩大支出");
        if(s.education()<6000)list.add("教育设施需要补充");if(s.health()<6000)list.add("医疗服务有待改善");
        if(s.welfare()<6000)list.add("民生保障水平偏低");if(s.infrastructure()<6000)list.add("交通和基础设施存在短板");
        if(s.business()<6000)list.add("企业服务与投资环境仍需改善");
        if(s.satisfaction()<5500)list.add("居民满意度较低");
        if(list.isEmpty())list.add("当前主要指标相对稳定，继续关注财政和就业");
        return list;
    }
    static void endDay(World w){
        if(w.governanceFocus!=0&&!canWork(w,w.playerId(),w.projects.get(w.governanceFocus)))w.governanceFocus=0;
        // NPC chiefs adjudicate after a seven-day review. Player chiefs retain explicit decision rights.
        for(BudgetOrder o:new ArrayList<>(w.budgetOrders.values()))if(o.status()==Decision.PENDING){
            if(Integrity.referral(w,Integrity.ReferralKind.BUDGET,o.id())!=null)continue;
            long age=w.date().toEpochDay()-o.submitted().toEpochDay(),head=chief(w,o.regionId());
            if(head!=0&&head!=w.playerId()&&age>=7){
                if(!Integrity.budgetConflicts(w,head,o.regionId(),o.spec()).isEmpty()){Integrity.recuse(w,head,Integrity.ReferralKind.BUDGET,o.id());continue;}
                boolean approve=!stressful(w,o.regionId())||o.spec().scale()<=100;
                decideBudget(w,head,o.id(),approve,approve?"组织审核通过":"债务压力下拒绝扩大预算");
            }else if(age>=30){
                w.budgetOrders.put(o.id(),new BudgetOrder(o.id(),o.regionId(),o.authorId(),o.submitted(),o.spec(),Decision.REJECTED,0,w.date(),null,"审批超期"));
            }
        }
        for(Project p:new ArrayList<>(w.projects.values()))if(p.status()==ProjectStatus.PROPOSED){
            if(Integrity.referral(w,Integrity.ReferralKind.PROJECT,p.id())!=null)continue;
            long age=w.date().toEpochDay()-p.submitted().toEpochDay(),head=chief(w,p.sponsor());
            if(head!=0&&head!=w.playerId()&&age>=7){
                if(!Integrity.projectConflicts(w,head,p).isEmpty()){Integrity.recuse(w,head,Integrity.ReferralKind.PROJECT,p.id());continue;}
                boolean approve=projectCount(w,p.sponsor(),false)<2&&(!stressful(w,p.sponsor())||p.type().category==Category.SERVICE||p.type().category==Category.WELFARE);
                decideProject(w,head,p.id(),approve,approve?"组织审核通过":"预算或并行项目约束");
            }else if(age>=30){
                w.projects.put(p.id(),new Project(p.id(),p.sponsor(),p.target(),p.authorId(),p.type(),p.submitted(),ProjectStatus.REJECTED,0,w.date(),w.date(),p.cost(),0,p.requiredWork(),0,"审批超期"));
            }
        }
        if(w.date().getDayOfMonth()==1&&(w.date().getMonthValue()-1)%3==0){
            for(State s:w.governance.values()){
                long region=s.regionId(),head=chief(w,region);if(head==0||head==w.playerId())continue;
                ProjectType priority=priority(s);
                Spec wanted=stressful(w,region)?Preset.AUSTERITY.spec:priority==ProjectType.TRANSPORT?Preset.INFRASTRUCTURE.spec:priority==ProjectType.INDUSTRY?Preset.INDUSTRIAL.spec:Preset.LIVELIHOOD.spec;
                Politics.Agenda advisory=Politics.advisory(w,region);
                if(advisory!=null&&!stressful(w,region))wanted=advisory.preset.spec;
                if(!wanted.equals(plan(w,region,w.date().withDayOfMonth(1).plusMonths(1)))&&budgetBlock(w,head,region,wanted)==null)submitBudget(w,head,region,wanted);
                if(projectCount(w,region,true)<2&&(!stressful(w,region)||priority.category==Category.SERVICE||priority.category==Category.WELFARE)&&projectBlock(w,head,region,region,priority)==null){
                    propose(w,head,region,region,priority);
                    Project p=null;for(Project q:w.projects.values())if(q.sponsor()==region&&q.authorId()==head&&q.status()==ProjectStatus.PROPOSED)p=q;
                    if(p!=null){if(Integrity.projectConflicts(w,head,p).isEmpty())decideProject(w,head,p.id(),true,"地方年度发展工作安排");else Integrity.recuse(w,head,Integrity.ReferralKind.PROJECT,p.id());}
                }
            }
        }
    }
    static boolean resolveReferral(World w,Integrity.Referral r,long reviewer,boolean requestApprove){
        boolean eligible=reviewer!=0&&Integrity.reviewer(w,r)==reviewer;
        if(r.kind()==Integrity.ReferralKind.BUDGET){
            BudgetOrder o=w.budgetOrders.get(r.referenceId());
            if(o==null||o.status()!=Decision.PENDING)throw new IllegalStateException("回避预算已非待审状态");
            boolean approve=eligible&&requestApprove&&(!stressful(w,o.regionId())||o.spec().scale()<=100);
            applyBudgetDecision(w,o,eligible?reviewer:0,approve,approve?"上级独立财政审核通过":"独立审核未通过");
            return approve;
        }
        Project p=w.projects.get(r.referenceId());
        if(p==null||p.status()!=ProjectStatus.PROPOSED)throw new IllegalStateException("回避项目已非待审状态");
        boolean approve=eligible&&requestApprove&&projectCount(w,p.sponsor(),false)<2&&(!stressful(w,p.sponsor())||p.type().category==Category.SERVICE||p.type().category==Category.WELFARE);
        applyProjectDecision(w,p,eligible?reviewer:0,approve,approve?"上级独立项目审核通过":"独立审核未通过");
        return approve;
    }
    static void validate(World w,Set<Long> used){
        if(w.governanceStarted==null||w.governanceStarted.isAfter(w.date())||!w.governance.keySet().equals(w.regions.keySet()))throw new IllegalStateException("地方治理数据缺失");
        for(var item:w.governance.entrySet()){
            State s=item.getValue();if(item.getKey()!=s.regionId())throw new IllegalStateException("治理地区错误");
            checkState(s.education(),s.health(),s.welfare(),s.infrastructure(),s.business(),s.satisfaction(),s.performance());
        }
        Set<Long> pending=new HashSet<>();Set<String> effective=new HashSet<>();
        for(BudgetOrder o:w.budgetOrders.values()){
            if(o.id()<=0||!used.add(o.id())||!w.regions.containsKey(o.regionId())||!w.persons.containsKey(o.authorId())||o.status()==null||o.spec()==null||o.submitted().isAfter(w.date()))throw new IllegalStateException("预算审批记录无效");
            if(o.status()==Decision.PENDING){if(!pending.add(o.regionId())||o.decided()!=null||o.effectiveMonth()!=null||o.decidedBy()!=0)throw new IllegalStateException("重复待审预算");}
            else if(o.decided()==null||o.decided().isBefore(o.submitted())||o.decided().isAfter(w.date())||o.decidedBy()!=0&&!w.persons.containsKey(o.decidedBy()))throw new IllegalStateException("预算审批日期错误");
            if(o.status()==Decision.APPROVED){if(o.decidedBy()==0||!o.decided().withDayOfMonth(1).plusMonths(1).equals(o.effectiveMonth())||!effective.add(o.regionId()+":"+o.effectiveMonth()))throw new IllegalStateException("批准预算生效期错误");}
            else if(o.effectiveMonth()!=null)throw new IllegalStateException("未批准预算不得生效");
        }
        Map<Long,Long> funding=new HashMap<>();Map<String,long[]> categoryFunding=new HashMap<>();Set<String> uniqueFunding=new HashSet<>();
        for(Funding f:w.projectFunding){
            Project p=w.projects.get(f.projectId());
            if(p==null||p.sponsor()!=f.regionId()||f.amount()<=0||p.decided()==null||p.decided().isAfter(f.month().plusMonths(1))||
                f.month().getDayOfMonth()!=1||!f.month().isBefore(w.date().withDayOfMonth(1))||!uniqueFunding.add(f.projectId()+":"+f.month()))throw new IllegalStateException("项目拨款记录无效");
            funding.merge(p.id(),f.amount(),Long::sum);
            long[] sums=categoryFunding.computeIfAbsent(f.regionId()+":"+f.month(),x->new long[4]);sums[p.type().category.ordinal()]+=f.amount();
        }
        Map<Long,Integer> active=new HashMap<>();
        for(Project p:w.projects.values()){
            if(p.id()<=0||!used.add(p.id())||!w.regions.containsKey(p.sponsor())||!inJurisdiction(w,p.sponsor(),p.target())||!w.persons.containsKey(p.authorId())||
                p.type()==null||p.status()==null||p.submitted().isAfter(w.date())||p.cost()<=0||p.funded()<0||p.funded()>p.cost()||p.work()<0||p.work()>p.requiredWork()||p.requiredWork()!=p.type().work||
                p.funded()!=funding.getOrDefault(p.id(),0L))throw new IllegalStateException("公共项目无效");
            if(p.status()==ProjectStatus.PROPOSED){
                if(p.decided()!=null||p.decidedBy()!=0||p.closed()!=null||p.funded()!=0||p.work()!=0)throw new IllegalStateException("未批准项目不能支出");
            }else if(p.decided()==null||p.decided().isBefore(p.submitted())||p.decided().isAfter(w.date())||p.decidedBy()!=0&&!w.persons.containsKey(p.decidedBy()))throw new IllegalStateException("项目审批信息无效");
            if(p.status()==ProjectStatus.ACTIVE){if(p.closed()!=null||p.decidedBy()==0)throw new IllegalStateException("在办项目状态错误");active.merge(p.sponsor(),1,Integer::sum);}
            if(p.status()==ProjectStatus.COMPLETED&&(p.funded()!=p.cost()||p.work()!=p.requiredWork()||p.closed()==null))throw new IllegalStateException("未完工项目不能验收");
            if(p.status()==ProjectStatus.REJECTED&&(p.funded()!=0||p.work()!=0||p.closed()==null))throw new IllegalStateException("被拒项目不能支出");
            if(p.closed()!=null&&(p.closed().isBefore(p.decided())||p.closed().isAfter(w.date())))throw new IllegalStateException("项目关闭日期错误");
        }
        for(int n:active.values())if(n>2)throw new IllegalStateException("同时执行项目过多");
        Map<String,Economy.FiscalReport> fiscal=new HashMap<>();
        for(Economy.FiscalReport f:w.fiscalHistory)fiscal.put(f.regionId()+":"+f.month(),f);
        Set<String> spends=new HashSet<>();
        for(Spend s:w.governanceSpending){
            String key=s.regionId()+":"+s.month();Economy.FiscalReport f=fiscal.get(key);
            if(!spends.add(key)||f==null||s.days()!=f.days()||s.base()<0||s.spec()==null||s.service()<0||s.welfare()<0||s.infrastructure()<0||s.industry()<0||
                s.operations()!=f.operations()||s.investment()!=f.investment())throw new IllegalStateException("治理预算与国库账目不符");
            long[] amounts=categoryFunding.getOrDefault(key,new long[4]);long sum=0;
            for(Category c:Category.values()){long val=amounts[c.ordinal()];if(val>ratio(s.amount(c),65,100))throw new IllegalStateException("项目超过分类预算");sum+=val;}
            if(s.projectFunding()!=sum)throw new IllegalStateException("项目资金重复或缺失");
        }
        if(!spends.containsAll(categoryFunding.keySet()))throw new IllegalStateException("项目拨款缺少预算");
        Set<String> reports=new HashSet<>();Map<Long,Review> latest=new HashMap<>();
        for(Review r:w.governanceReviews){
            String key=r.regionId()+":"+r.month();if(!spends.contains(key)||!reports.add(key)||r.days()<1||r.days()>r.month().lengthOfMonth()||r.completed()<0)throw new IllegalStateException("治理月报无效");
            checkState(r.education(),r.health(),r.welfare(),r.infrastructure(),r.business(),r.satisfaction(),r.performance());latest.put(r.regionId(),r);
        }
        if(!reports.equals(spends))throw new IllegalStateException("治理报表不完整");
        for(State s:w.governance.values()){
            Review r=latest.get(s.regionId());
            if(r!=null&&(r.education()!=s.education()||r.health()!=s.health()||r.welfare()!=s.welfare()||r.infrastructure()!=s.infrastructure()||r.business()!=s.business()||r.satisfaction()!=s.satisfaction()||r.performance()!=s.performance()))throw new IllegalStateException("治理期末指标不一致");
        }
        if(w.governanceFocus!=0&&!canWork(w,w.playerId(),w.projects.get(w.governanceFocus)))throw new IllegalStateException("项目工作焦点无效");
    }
    private static void checkState(int edu,int health,int welfare,int infra,int business,int satisfaction,int performance){
        for(int v:new int[]{edu,health,welfare,infra,business,satisfaction})if(v<0||v>10000)throw new IllegalStateException("公共指标越界");
        if(performance<0||performance>100)throw new IllegalStateException("治理考核越界");
    }
}
