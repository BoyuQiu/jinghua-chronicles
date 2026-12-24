package game.jinghua.core;

import java.time.LocalDate;
import java.util.*;
import static game.jinghua.core.World.*;
import static game.jinghua.core.PersonLife.*;

/** Dynamic families, dependents, private careers and bounded life events; all rules fictional. */
public final class FamilyLife {
    private FamilyLife(){}
    public enum UnionStatus {DATING("恋爱"), MARRIED("已婚"), ENDED("已结束");public final String label;UnionStatus(String s){label=s;}}
    public enum SchoolTrack {GENERAL("普通教育"), VOCATIONAL("职业教育"), HIGHER("高等教育");public final String label;SchoolTrack(String s){label=s;}}
    public enum JobStatus {PENDING("待回复"), HIRED("录用"), REJECTED("未录用"), WITHDRAWN("撤回");public final String label;JobStatus(String s){label=s;}}
    public enum CostKind {HEALTHCARE("医疗支出"), REPAIR("家庭维修");public final String label;CostKind(String s){label=s;}}
    public record Residence(long person,long household,LocalDate since){}
    public record Union(long id,long a,long b,LocalDate started,LocalDate married,LocalDate ended,UnionStatus status){
        public long other(long id){return id==a?b:id==b?a:0;}
    }
    public record Parentage(long child,long parentA,long parentB){}
    public record Pregnancy(long id,long unionId,long gestationalParent,long otherParent,LocalDate begun,LocalDate due,long child){}
    public record ChildPlan(long personId,SchoolTrack track,LocalDate updated){}
    public record Illness(long id,long person,LocalDate opened,LocalDate due,int severity,LocalDate treated,LocalDate recovered){}
    public record LifeCost(long id,long owner,CostKind kind,LocalDate date,long amount,long journalId){}
    public record Job(long id,long person,Occupation occupation,LocalDate submitted,LocalDate due,LocalDate decided,JobStatus status){}
    private static Random rng(World w,long id,long salt){return new Random(w.seed()^id*0x9e3779b97f4a7c15L^w.date().toEpochDay()*0xd1b54a32d192ed03L^salt);}
    private static int clamp(int n){return Math.max(0,Math.min(100,n));}
    static void initialize(World w){
        w.familyStarted=w.date();
        for(Person p:w.persons.values())w.residences.add(new Residence(p.id(),p.householdId(),w.date()));
        for(Relationship a:w.relationships.values())if(a.kind().equals("父亲")||a.kind().equals("母亲")){
            Parentage old=w.parentage.get(a.fromId());long first=old==null?0:old.parentA(),second=old==null?0:old.parentB();
            if(a.kind().equals("父亲"))first=a.toId();else second=a.toId();
            w.parentage.put(a.fromId(),new Parentage(a.fromId(),first,second));
        }
        for(Relationship r:w.relationships.values())if(r.kind().equals("配偶")&&r.fromId()<r.toId()&&activeUnion(w,r.fromId())==null&&activeUnion(w,r.toId())==null){
            if(relation(w,r.toId(),r.fromId())!=null&&relation(w,r.toId(),r.fromId()).kind().equals("配偶")&&w.persons.get(r.fromId()).householdId()==w.persons.get(r.toId()).householdId()){
                long id=w.allocate();w.unions.put(id,new Union(id,r.fromId(),r.toId(),w.date(),w.date(),null,UnionStatus.MARRIED));
            }
        }
    }
    public static Union activeUnion(World w,long person){for(Union u:w.unions.values())if(u.status()!=UnionStatus.ENDED&&u.other(person)!=0)return u;return null;}
    public static long partner(World w,long person){Union u=activeUnion(w,person);return u==null?0:u.other(person);}
    public static List<Person> children(World w,long person){
        List<Person> list=new ArrayList<>();for(Parentage p:w.parentage.values())if(p.parentA()==person||p.parentB()==person)list.add(w.persons.get(p.child()));return list;
    }
    public static boolean dependent(World w,long id){
        Profile p=w.profile(id);return p!=null&&(p.occupation()==Occupation.CHILD||p.occupation()==Occupation.STUDENT);
    }
    public static long childDailyCost(World w,long id){
        if(!dependent(w,id))return 0;int age=w.persons.get(id).age(w.date());
        if(age<6)return 3500;if(age<15)return 2000;
        ChildPlan p=w.childPlans.get(id);return p!=null&&p.track()==SchoolTrack.HIGHER?4500:p!=null&&p.track()==SchoolTrack.VOCATIONAL?3200:2500;
    }
    public static boolean parentOf(World w,long p,long c){Parentage x=w.parentage.get(c);return x!=null&&(x.parentA()==p||x.parentB()==p);}
    private static Set<Long> ancestors(World w,long id,int levels){
        Set<Long> s=new HashSet<>();Set<Long> next=new HashSet<>();next.add(id);
        for(int i=0;i<levels;i++){
            Set<Long> out=new HashSet<>();for(long p:next){Parentage a=w.parentage.get(p);if(a!=null){if(a.parentA()!=0)out.add(a.parentA());if(a.parentB()!=0)out.add(a.parentB());}}
            s.addAll(out);next=out;
        }return s;
    }
    public static boolean closeKin(World w,long a,long b){
        if(a==b||a==0||b==0)return false;
        Set<Long> x=ancestors(w,a,3),y=ancestors(w,b,3);
        if(x.contains(b)||y.contains(a))return true;
        x.retainAll(y);return !x.isEmpty();
    }
    /** Historical interval lookup allows both residences on the exact move date. */
    public static Set<Long> householdsOn(World w,long person,LocalDate date){
        return householdsOn(w,person,date,w.residences);
    }
    private static Set<Long> householdsOn(World w,long person,LocalDate date,Iterable<Residence> records){
        Set<Long> result=new HashSet<>();Residence previous=null;
        for(Residence r:records)if(r.person()==person){
            if(r.since().isAfter(date)){
                if(previous==null&&r.since().equals(w.familyStarted))result.add(r.household());
                break;
            }
            if(r.since().equals(date)&&previous!=null)result.add(previous.household());
            if(r.since().equals(date))result.add(r.household());
            previous=r;
        }
        if(previous!=null)result.add(previous.household());return result;
    }
    /** Derived, validation-only index: no persistence or mutation of authoritative residences. */
    static final class ResidenceHistory {
        private final World world;
        private final Map<Long,List<Residence>> byPerson=new HashMap<>();
        ResidenceHistory(World world){
            this.world=world;
            for(Residence row:world.residences)byPerson.computeIfAbsent(row.person(),k->new ArrayList<>()).add(row);
        }
        Set<Long> households(long person,LocalDate date){
            return householdsOn(world,person,date,byPerson.getOrDefault(person,Collections.emptyList()));
        }
        boolean member(long person,long household,LocalDate date){return households(person,date).contains(household);}
        boolean support(long payer,long household,LocalDate date){
            if(!world.persons.containsKey(payer)||!world.households.containsKey(household))return false;
            for(Parentage a:world.parentage.values())if((a.parentA()==payer||a.parentB()==payer)&&!world.persons.get(a.child()).birth().isAfter(date)&&member(a.child(),household,date))return true;
            return false;
        }
    }
    public static boolean memberOn(World w,long person,long household,LocalDate date){return householdsOn(w,person,date).contains(household);}
    public static boolean cohabitedOn(World w,long a,long b,LocalDate date){
        Set<Long> h=householdsOn(w,a,date);h.retainAll(householdsOn(w,b,date));return !h.isEmpty();
    }
    private static boolean initialHouseholdKin(World w,long a,long b){
        // Pre-existing household members are treated as relatives unless an explicit union exists.
        if(w.unions.values().stream().anyMatch(u->u.other(a)==b))return false;
        Long firstA=null,firstB=null;
        for(Residence r:w.residences){if(firstA==null&&r.person()==a)firstA=r.household();if(firstB==null&&r.person()==b)firstB=r.household();if(firstA!=null&&firstB!=null)break;}
        return firstA!=null&&firstA.equals(firstB);
    }
    public static Relationship relation(World w,long a,long b){for(Relationship r:w.relationships.values())if(r.fromId()==a&&r.toId()==b)return r;return null;}
    private static boolean mutual(World w,long a,long b,int affinity,int trust){
        Relationship x=relation(w,a,b),y=relation(w,b,a);
        return x!=null&&y!=null&&x.affinity()>=affinity&&y.affinity()>=affinity&&x.trust()>=trust&&y.trust()>=trust&&w.profile(a).stress()<85&&w.profile(b).stress()<85;
    }
    private static void label(World w,long a,long b,String kind,int affinity,int trust){
        Relationship old=relation(w,a,b);long id=old==null?w.allocate():old.id();
        w.relationships.put(id,new Relationship(id,a,b,kind,old==null?affinity:old.affinity(),old==null?trust:old.trust(),w.date(),old==null?0:old.interactions()));
    }
    public static String datingBlock(World w,long a,long b){
        Person x=w.persons.get(a),y=w.persons.get(b);
        if(x==null||y==null||a==b||x.age(w.date())<18||y.age(w.date())<18)return "恋爱双方必须为成年人";
        if(x.regionId()!=y.regionId())return "目前仅支持同居住地区发展恋爱";
        if(activeUnion(w,a)!=null||activeUnion(w,b)!=null)return "一方已有伴侣";
        if(x.householdId()==y.householdId()||closeKin(w,a,b)||initialHouseholdKin(w,a,b))return "近亲或原家庭成员不可建立恋爱关系";
        if(!mutual(w,a,b,40,40))return "双方好感、信任至少40，且关系状态适合";
        return null;
    }
    public static void date(World w,long other){startDating(w,w.playerId(),other);w.validate();}
    private static void startDating(World w,long a,long b){
        String why=datingBlock(w,a,b);if(why!=null)throw new IllegalArgumentException(why);
        long id=w.allocate();w.unions.put(id,new Union(id,a,b,w.date(),null,null,UnionStatus.DATING));
        label(w,a,b,"恋人",50,50);label(w,b,a,"恋人",50,50);
        if(a==w.playerId()||b==w.playerId())w.log(EventKind.LIFE,w.playerId(),"双方确认恋爱关系。");
    }
    public static String marriageBlock(World w,long person){
        Union u=activeUnion(w,person);if(u==null||u.status()!=UnionStatus.DATING)return "目前没有恋爱中的伴侣";
        if(w.date().isBefore(u.started().plusDays(30)))return "恋爱需持续至少30日";
        if(!mutual(w,u.a(),u.b(),60,55))return "双方好感至少60、信任至少55，且状态适合";
        return null;
    }
    public static void marry(World w){marry(w,w.playerId());refresh(w);w.validate();}
    private static void marry(World w,long person){
        String why=marriageBlock(w,person);if(why!=null)throw new IllegalArgumentException(why);
        Union u=activeUnion(w,person);Person a=w.persons.get(u.a()),b=w.persons.get(u.b());
        long h=newHousehold(w,a.name()+"与"+b.name()+"家庭",a.regionId());
        Set<Long> movers=new LinkedHashSet<>();movers.add(a.id());movers.add(b.id());
        for(Person parent:Arrays.asList(a,b))for(Person child:children(w,parent.id()))if(dependent(w,child.id())&&child.householdId()==parent.householdId())movers.add(child.id());
        moveTogether(w,new ArrayList<>(movers),h);
        w.unions.put(u.id(),new Union(u.id(),u.a(),u.b(),u.started(),w.date(),null,UnionStatus.MARRIED));
        label(w,u.a(),u.b(),"配偶",70,70);label(w,u.b(),u.a(),"配偶",70,70);
        w.log(EventKind.LIFE,u.other(w.playerId())!=0?w.playerId():u.a(),a.name()+"与"+b.name()+"结婚并组建新的独立家庭。");
    }
    public static void separate(World w){separate(w,w.playerId());refresh(w);w.validate();}
    private static void separate(World w,long person){
        Union u=activeUnion(w,person);if(u==null)throw new IllegalArgumentException("没有在续伴侣关系");
        long other=u.other(person);
        if(u.status()==UnionStatus.MARRIED){
            Person p=w.persons.get(other);
            long h=newHousehold(w,p.name()+"家庭",p.regionId());
            List<Long> movers=new ArrayList<>();movers.add(other);
            for(Person child:children(w,other))if(dependent(w,child.id())&&child.householdId()==p.householdId()&&!parentOf(w,person,child.id()))movers.add(child.id());
            moveTogether(w,movers,h); // joint children stay; a parent's separately related dependents follow that parent
        }
        w.unions.put(u.id(),new Union(u.id(),u.a(),u.b(),u.started(),u.married(),w.date(),UnionStatus.ENDED));
        label(w,u.a(),u.b(),u.married()==null?"前恋人":"前配偶",0,30);label(w,u.b(),u.a(),u.married()==null?"前恋人":"前配偶",0,30);
        if(u.other(w.playerId())!=0)w.log(EventKind.LIFE,w.playerId(),u.married()==null?"双方结束恋爱关系。":"婚姻关系结束，个人财产仍独立，子女留原家庭。");
    }
    private static long newHousehold(World w,String name,long region){
        long id=w.allocate();w.households.put(id,new Household(id,name,region));Finance.newHousehold(w,id);return id;
    }
    private static void moveTogether(World w,List<Long> persons,long h){
        Set<Long> old=new LinkedHashSet<>();for(long id:persons)old.add(w.persons.get(id).householdId());
        for(long o:old)Finance.settleHousehold(w,o);
        for(long id:persons){Person p=w.persons.get(id);Household dest=w.households.get(h);
            w.persons.put(id,new Person(id,p.name(),p.gender(),p.birth(),dest.regionId(),h));w.residences.add(new Residence(id,h,w.date()));}
    }
    private static void refresh(World w){Integrity.positionChanged(w);Politics.positionChanged(w);}
    public static Pregnancy pregnancy(World w,long person){
        for(Pregnancy p:w.pregnancies.values())if(p.child()==0&&(p.gestationalParent()==person||p.otherParent()==person))return p;return null;
    }
    private static long gestational(World w,Union u){
        Person a=w.persons.get(u.a()),b=w.persons.get(u.b());
        if(a.gender().equals("女")&&b.gender().equals("男")&&a.age(w.date())<=43&&b.age(w.date())<=60)return a.id();
        if(b.gender().equals("女")&&a.gender().equals("男")&&b.age(w.date())<=43&&a.age(w.date())<=60)return b.id();
        return 0;
    }
    public static String childBlock(World w,long person){
        Union u=activeUnion(w,person);if(u==null||u.status()!=UnionStatus.MARRIED)return "生育计划仅适用于已婚伴侣";
        if(pregnancy(w,u.a())!=null||pregnancy(w,u.b())!=null)return "已有未完成的生育计划";
        if(!mutual(w,u.a(),u.b(),65,60))return "双方关系尚未达到共同计划条件";
        if(gestational(w,u)==0)return "当前生育组合不满足本游戏的年龄与角色设定";
        for(long id:new long[]{u.a(),u.b()}){
            List<Person> kids=children(w,id);
            if(kids.stream().filter(p->dependent(w,p.id())).count()>=2)return "当前版本每位家长最多2名受抚养子女";
            if(kids.stream().anyMatch(p->p.age(w.date())<2))return "家庭正在照顾不足2岁的孩子";
        }
        return null;
    }
    public static void planChild(World w){planChild(w,w.playerId());w.validate();}
    private static void planChild(World w,long person){
        String why=childBlock(w,person);if(why!=null)throw new IllegalArgumentException(why);
        Union u=activeUnion(w,person);long parent=gestational(w,u),id=w.allocate();
        w.pregnancies.put(id,new Pregnancy(id,u.id(),parent,u.other(parent),w.date(),w.date().plusDays(280),0));
        if(u.other(w.playerId())!=0)w.log(EventKind.LIFE,w.playerId(),"双方建立生育计划，预计 "+w.date().plusDays(280)+" 迎来新成员。");
    }
    private static void born(World w,Pregnancy p){
        Person parent=w.persons.get(p.gestationalParent()),other=w.persons.get(p.otherParent());
        long id=w.allocate();Random r=rng(w,id,103);String gender=r.nextBoolean()?"男":"女";
        String surname=other.name().substring(0,Character.charCount(other.name().codePointAt(0)));
        String[] names={"知远","宁和","思齐","安悦","晏清","嘉禾","景澄","明初","乐成","望舒","亦宁","予安"};
        String name=surname+names[r.nextInt(names.length)];
        Set<String> used=new HashSet<>();for(Person person:w.persons.values())used.add(person.name());
        if(used.contains(name))name+="·"+id;
        w.persons.put(id,new Person(id,name,gender,w.date(),parent.regionId(),parent.householdId()));
        w.residences.add(new Residence(id,parent.householdId(),w.date()));
        Background bg=Governance.jurisdiction(w,parent.id())!=0||Governance.jurisdiction(w,other.id())!=0?Background.PUBLIC_SERVICE:w.profile(parent.id()).background();
        w.profiles.put(id,new Profile(Education.PRESCHOOL,bg,Trait.values()[r.nextInt(Trait.values().length)],Occupation.CHILD,5,0,10,10,20,92,90,0,80,0,0,0,0,0,Action.NONE,Collections.singletonList(new Career(w.date(),Occupation.CHILD,0))));
        Finance.newPerson(w,id);
        w.cadres.put(id,new Bureaucracy.Cadre(id,Bureaucracy.Rank.NONE,0,0,0,0,60,50,0,0,0));
        w.politics.put(id,new Politics.Profile(id,null,50,null));
        w.parentage.put(id,new Parentage(id,parent.id(),other.id()));
        w.childPlans.put(id,new ChildPlan(id,SchoolTrack.GENERAL,w.date()));
        for(long a:new long[]{parent.id(),other.id()}){
            label(w,id,a,"父母",80,90);label(w,a,id,"子女",85,90);
        }
        w.pregnancies.put(p.id(),new Pregnancy(p.id(),p.unionId(),p.gestationalParent(),p.otherParent(),p.begun(),p.due(),id));
        w.log(EventKind.LIFE,parent.id()==w.playerId()||other.id()==w.playerId()?w.playerId():parent.id(),"家庭新成员 "+name+" 出生，新增独立人物与账户。");
    }
    public static String educationBlock(World w,long child,SchoolTrack track){
        Person p=w.persons.get(child);
        if(track==null||p==null||!parentOf(w,w.playerId(),child)||!dependent(w,child)||p.age(w.date())<15||p.age(w.date())>=18)return "仅父母可为15–17岁受抚养子女选择后续教育路径";
        return null;
    }
    public static void education(World w,long child,SchoolTrack track){
        String why=educationBlock(w,child,track);if(why!=null)throw new IllegalArgumentException(why);
        w.childPlans.put(child,new ChildPlan(child,track,w.date()));w.validate();
    }
    private static void progressEducation(World w,Person p){
        long id=p.id();int age=p.age(w.date());Profile profile=w.profile(id);
        if(!w.childPlans.containsKey(id))return;
        SchoolTrack track=w.childPlans.get(id).track();
        if(age==6&&profile.occupation()==Occupation.CHILD){PersonLife.changeEducation(w,id,Education.PRIMARY);PersonLife.changeOccupation(w,id,Occupation.STUDENT,0);}
        else if(age==12&&profile.education()==Education.PRIMARY)PersonLife.changeEducation(w,id,Education.LOWER_SECONDARY);
        else if(age==15&&profile.education()==Education.LOWER_SECONDARY){
            PersonLife.changeEducation(w,id,Education.SECONDARY);
            if(!parentOf(w,w.playerId(),id)){
                long familyCash=w.persons.values().stream().filter(q->q.householdId()==p.householdId()&&!dependent(w,q.id())).mapToLong(q->Finance.cash(w,q.id())).sum();
                SchoolTrack auto=profile.knowledge()>=55&&familyCash>=1_000_000?SchoolTrack.HIGHER:profile.knowledge()>=35?SchoolTrack.VOCATIONAL:SchoolTrack.GENERAL;
                w.childPlans.put(id,new ChildPlan(id,auto,w.date()));
            }
        }
        else if(age==18&&profile.occupation()==Occupation.STUDENT&&track!=SchoolTrack.HIGHER){
            Finance.settleHousehold(w,p.householdId());
            if(track==SchoolTrack.VOCATIONAL)PersonLife.changeEducation(w,id,Education.VOCATIONAL);
            PersonLife.changeOccupation(w,id,track==SchoolTrack.VOCATIONAL?Occupation.TECHNICIAN:Occupation.OFFICE,0);
        }else if(age==21&&profile.occupation()==Occupation.STUDENT){
            Finance.settleHousehold(w,p.householdId());
            PersonLife.changeEducation(w,id,Education.BACHELOR);PersonLife.changeOccupation(w,id,Occupation.TEACHER,0);
        }
        if(w.profile(id).occupation()!=profile.occupation()||w.profile(id).education()!=profile.education()){
            if(parentOf(w,w.playerId(),id)||id==w.playerId())w.log(EventKind.LIFE,w.playerId(),p.name()+" 成长阶段更新："+w.profile(id).education().label+" / "+w.profile(id).occupation().label);
        }
    }
    static void startDay(World w,LocalDate previous){
        for(Person p:new ArrayList<>(w.persons.values())){
            if(p.age(w.date())>p.age(previous)){progressEducation(w,p);if(p.age(w.date())>=65)PersonLife.lifeEffect(w,p.id(),-3,-2,0,0);}
            if(p.age(w.date())>=65&&Bureaucracy.currentPosition(w,p.id())==0&&w.profile(p.id()).occupation()!=Occupation.RETIRED&&!dependent(w,p.id())){
                PersonLife.changeOccupation(w,p.id(),Occupation.RETIRED,0);
                if(p.id()==w.playerId())w.log(EventKind.LIFE,p.id(),"达到退休年龄，进入退休生活。");
            }
        }
    }
    public static Illness illness(World w,long person){for(Illness i:w.illnesses.values())if(i.person()==person&&i.recovered()==null)return i;return null;}
    static Illness openIllness(World w,long id,int severity){
        if(!w.persons.containsKey(id)||illness(w,id)!=null||severity<1||severity>3)throw new IllegalArgumentException("无效健康事件");
        long key=w.allocate();Illness i=new Illness(key,id,w.date(),w.date().plusDays(5+severity*3L),severity,null,null);
        w.illnesses.put(key,i);PersonLife.lifeEffect(w,id,-severity*4,-severity*3,severity*3,-severity*2);
        if(id==w.playerId()||w.persons.get(id).householdId()==w.player().householdId())w.log(EventKind.LIFE,id,"出现健康事件，影响日常精力与状态。");
        return i;
    }
    public static String treatmentBlock(World w,long person){
        Illness i=illness(w,person);if(i==null||i.treated()!=null)return "没有需要处理的健康事件";
        if(person!=w.playerId()&&w.persons.get(person).householdId()!=w.player().householdId())return "仅本人或同住家庭成员";
        return null;
    }
    static void treat(World w,long id){
        String why=treatmentBlock(w,id);if(why!=null)throw new IllegalArgumentException(why);treatInternal(w,id);
    }
    private static void treatInternal(World w,long person){
        Illness i=illness(w,person);if(i==null||i.treated()!=null)return;
        long owner=dependent(w,person)?w.persons.get(person).householdId():person;
        long cost=Economy.indexedCost(w,w.persons.get(person).regionId(),12_000L*i.severity());
        cost(w,owner,CostKind.HEALTHCARE,cost);
        LocalDate due=w.date().plusDays(Math.max(2,4-i.severity()));
        if(i.due().isBefore(due))due=i.due();
        w.illnesses.put(i.id(),new Illness(i.id(),i.person(),i.opened(),due,i.severity(),w.date(),null));
        if(person==w.playerId()||w.persons.get(person).householdId()==w.player().householdId())w.log(EventKind.LIFE,person,"健康事件已处理，产生实际家庭或个人医疗支出。");
    }
    private static void cost(World w,long owner,CostKind kind,long amount){
        long entry=Finance.lifeCost(w,owner,amount);w.lifeCosts.add(new LifeCost(w.allocate(),owner,kind,w.date(),amount,entry));
    }
    static void day(World w){
        for(Illness i:new ArrayList<>(w.illnesses.values()))if(i.recovered()==null){
            if(!w.date().isBefore(i.due())){
                w.illnesses.put(i.id(),new Illness(i.id(),i.person(),i.opened(),i.due(),i.severity(),i.treated(),w.date()));
                PersonLife.lifeEffect(w,i.person(),4,4,-3,3);
                if(i.person()==w.playerId()||w.persons.get(i.person()).householdId()==w.player().householdId())w.log(EventKind.LIFE,i.person(),"本次健康事件已结束。");
            }else{
                if(i.person()!=w.playerId()&&i.treated()==null&&!w.date().isBefore(i.opened().plusDays(3)))treatInternal(w,i.person());
                PersonLife.lifeEffect(w,i.person(),i.treated()==null?-1:0,-i.severity(),1,-1);
            }
        }
    }
    public static boolean supportEligibleOn(World w,long payer,long household,LocalDate date){
        if(!w.persons.containsKey(payer)||!w.households.containsKey(household))return false;
        for(Parentage a:w.parentage.values())if((a.parentA()==payer||a.parentB()==payer)&&!w.persons.get(a.child()).birth().isAfter(date)&&memberOn(w,a.child(),household,date))return true;
        return false;
    }
    static void month(World w){
        for(Parentage a:w.parentage.values()){
            Person child=w.persons.get(a.child());if(!dependent(w,child.id()))continue;
            for(long payer:new long[]{a.parentA(),a.parentB()})if(payer!=0&&w.persons.get(payer).householdId()!=child.householdId()){
                long amount=Math.min(Economy.indexedCost(w,child.regionId(),30_000),Math.max(0,Finance.cash(w,payer)-30_000));
                if(amount>0)Finance.childSupport(w,payer,child.householdId(),amount);
            }
        }
    }
    public static Job pendingJob(World w,long id){for(Job j:w.jobs.values())if(j.person()==id&&j.status()==JobStatus.PENDING)return j;return null;}
    public static String jobBlock(World w,long id,Occupation job){
        Person p=w.persons.get(id);
        if(p==null||p.age(w.date())<18||p.age(w.date())>=65||dependent(w,id)||Bureaucracy.currentPosition(w,id)!=0||w.profile(id).occupation()==Occupation.RETIRED)return "当前不能参加私人职业招聘";
        if(job!=Occupation.OFFICE&&job!=Occupation.TECHNICIAN&&job!=Occupation.TEACHER&&job!=Occupation.INDEPENDENT)return "不是可申请职业";
        if(w.profile(id).occupation()==job)return "已经从事该职业";
        if(pendingJob(w,id)!=null)return "已有待回复的私人招聘";
        return null;
    }
    public static void applyJob(World w,Occupation job){submitJob(w,w.playerId(),job);w.validate();}
    private static void submitJob(World w,long id,Occupation job){
        String why=jobBlock(w,id,job);if(why!=null)throw new IllegalArgumentException(why);
        long key=w.allocate();w.jobs.put(key,new Job(key,id,job,w.date(),w.date().plusDays(7),null,JobStatus.PENDING));
        if(id==w.playerId())w.log(EventKind.LIFE,id,"已提交 "+job.label+" 招聘申请。");
    }
    public static void withdrawJob(World w){
        Job j=pendingJob(w,w.playerId());if(j==null)throw new IllegalArgumentException("暂无待办招聘");
        w.jobs.put(j.id(),new Job(j.id(),j.person(),j.occupation(),j.submitted(),j.due(),w.date(),JobStatus.WITHDRAWN));w.validate();
    }
    private static boolean qualifies(World w,Job j){
        long id=j.person();Profile p=w.profile(id);
        if(Bureaucracy.currentPosition(w,id)!=0||w.persons.get(id).age(w.date())>=65||dependent(w,id)||p.occupation()==Occupation.RETIRED)return false;
        return switch(j.occupation()){case OFFICE->p.knowledge()>=30;case TECHNICIAN->p.knowledge()>=50;case TEACHER->p.education().level>=Education.BACHELOR.level;case INDEPENDENT->p.communication()>=35;default->false;};
    }
    static void endDay(World w){
        for(Pregnancy p:new ArrayList<>(w.pregnancies.values()))if(p.child()==0&&!w.date().isBefore(p.due()))born(w,p);
        for(Job j:new ArrayList<>(w.jobs.values()))if(j.status()==JobStatus.PENDING&&!w.date().isBefore(j.due())){
            boolean ok=qualifies(w,j);
            if(ok)PersonLife.changeOccupation(w,j.person(),j.occupation(),0);
            w.jobs.put(j.id(),new Job(j.id(),j.person(),j.occupation(),j.submitted(),j.due(),w.date(),ok?JobStatus.HIRED:JobStatus.REJECTED));
            if(j.person()==w.playerId())w.log(EventKind.LIFE,j.person(),ok?"私人招聘通过，新职业工资已生效。":"私人招聘未通过，原职业不变。");
        }
        if(w.date().getDayOfMonth()==1&&(w.date().getMonthValue()-1)%3==0){
            // Independent adult NPC relationships, not player-controlled.
            List<Person> all=new ArrayList<>(w.persons.values());Set<Long> paired=new HashSet<>();
            for(Person a:all)if(a.id()!=w.playerId()&&activeUnion(w,a.id())==null&&a.age(w.date())>=18&&a.age(w.date())<=60&&rng(w,a.id(),601).nextInt(100)<8){
                for(Person b:all)if(a.id()!=b.id()&&b.id()!=w.playerId()&&b.age(w.date())<=60&&!paired.contains(b.id())&&datingBlock(w,a.id(),b.id())==null){
                    startDating(w,a.id(),b.id());paired.add(a.id());paired.add(b.id());break;
                }
            }
            for(Union u:new ArrayList<>(w.unions.values()))if(u.other(w.playerId())==0&&u.status()!=UnionStatus.ENDED){
                if(u.status()==UnionStatus.DATING&&marriageBlock(w,u.a())==null&&rng(w,u.id(),602).nextInt(100)<30)marry(w,u.a());
                else if(u.status()==UnionStatus.MARRIED&&childBlock(w,u.a())==null&&rng(w,u.id(),603).nextInt(100)<12)planChild(w,u.a());
            }
            for(Person p:all){
                long id=p.id();
                if(id!=w.playerId()&&p.age(w.date())>=18&&p.age(w.date())<65&&w.profile(id).occupation()==Occupation.JOBSEEKER&&pendingJob(w,id)==null&&rng(w,id,605).nextInt(100)<25)
                    submitJob(w,id,Occupation.OFFICE);
                int chance=1+(p.age(w.date())>=65?4:0)+(w.profile(id).health()<55?4:0);
                if(illness(w,id)==null&&rng(w,id,606).nextInt(100)<chance)openIllness(w,id,p.age(w.date())>=65?2:1);
            }
            for(Household h:w.households.values())if(w.persons.values().stream().anyMatch(p->p.householdId()==h.id())&&rng(w,h.id(),607).nextInt(100)<3){
                cost(w,h.id(),CostKind.REPAIR,Economy.indexedCost(w,h.regionId(),25_000));
                if(h.id()==w.player().householdId())w.log(EventKind.LIFE,w.playerId(),"家庭发生维修支出，已记入共同账户。");
            }
        }
    }
    static void validate(World w,Set<Long> used){
        if(w.familyStarted==null||w.familyStarted.isAfter(w.date()))throw new IllegalStateException("家庭模块缺失");
        Map<Long,Residence> latest=new HashMap<>();LocalDate before=w.familyStarted;
        for(Residence r:w.residences){
            if(!w.persons.containsKey(r.person())||!w.households.containsKey(r.household())||!valid(w,r.since())||r.since().isBefore(before)||r.since().isBefore(w.persons.get(r.person()).birth()))throw new IllegalStateException("居住历史错误");
            latest.put(r.person(),r);before=r.since();
        }
        if(!latest.keySet().equals(w.persons.keySet()))throw new IllegalStateException("居住历史缺失");
        for(Person p:w.persons.values())if(latest.get(p.id()).household()!=p.householdId()||w.households.get(p.householdId()).regionId()!=p.regionId())throw new IllegalStateException("期末家庭不一致");
        for(var e:w.parentage.entrySet()){
            Parentage p=e.getValue();Person c=w.persons.get(p.child());
            if(e.getKey()!=p.child()||c==null||p.parentA()==0&&p.parentB()==0||p.parentA()!=0&&p.parentA()==p.parentB())throw new IllegalStateException("亲子记录错误");
            for(long id:new long[]{p.parentA(),p.parentB()})if(id!=0&&(!w.persons.containsKey(id)||id==p.child()||w.persons.get(id).birth().isAfter(c.birth().minusYears(18))))throw new IllegalStateException("亲子年龄或引用错误");
        }
        Set<Long> partnered=new HashSet<>();
        for(var e:w.unions.entrySet()){
            Union u=e.getValue();if(e.getKey()!=u.id()||u.id()<=0||!used.add(u.id())||!w.persons.containsKey(u.a())||!w.persons.containsKey(u.b())||u.a()==u.b()||!valid(w,u.started())||u.status()==null||u.married()!=null&&(!valid(w,u.married())||u.married().isBefore(u.started()))||u.ended()!=null&&(!valid(w,u.ended())||u.ended().isBefore(u.started())||u.married()!=null&&u.ended().isBefore(u.married())))throw new IllegalStateException("伴侣记录错误");
            if(u.status()==UnionStatus.ENDED){if(u.ended()==null)throw new IllegalStateException("伴侣结束日期错误");}
            else if(u.ended()!=null||!partnered.add(u.a())||!partnered.add(u.b())||u.status()==UnionStatus.MARRIED&&(u.married()==null||w.persons.get(u.a()).householdId()!=w.persons.get(u.b()).householdId())||u.status()==UnionStatus.DATING&&u.married()!=null)throw new IllegalStateException("伴侣状态错误");
        }
        Set<Long> pending=new HashSet<>(),born=new HashSet<>();
        for(var e:w.pregnancies.entrySet()){
            Pregnancy p=e.getValue();Union u=w.unions.get(p.unionId());
            if(e.getKey()!=p.id()||p.id()<=0||!used.add(p.id())||u==null||u.other(p.gestationalParent())!=p.otherParent()||p.gestationalParent()==p.otherParent()||!valid(w,p.begun())||u.married()==null||p.begun().isBefore(u.married())||!p.begun().plusDays(280).equals(p.due()))throw new IllegalStateException("生育计划错误");
            if(p.child()==0){if(!pending.add(p.gestationalParent())||!pending.add(p.otherParent())||!w.date().isBefore(p.due()))throw new IllegalStateException("未结生育计划错误");}
            else if(!born.add(p.child())||!parentOf(w,p.gestationalParent(),p.child())||!parentOf(w,p.otherParent(),p.child())||!w.persons.get(p.child()).birth().equals(p.due()))throw new IllegalStateException("出生记录错误");
        }
        for(var e:w.childPlans.entrySet()){ChildPlan p=e.getValue();if(e.getKey()!=p.personId()||!w.persons.containsKey(p.personId())||!w.parentage.containsKey(p.personId())||p.track()==null||!valid(w,p.updated()))throw new IllegalStateException("成长计划错误");}
        Set<Long> sick=new HashSet<>();
        for(var e:w.illnesses.entrySet()){Illness i=e.getValue();if(e.getKey()!=i.id()||i.id()<=0||!used.add(i.id())||!w.persons.containsKey(i.person())||!valid(w,i.opened())||i.due()==null||!i.due().isAfter(i.opened())||i.severity()<1||i.severity()>3||i.treated()!=null&&(!valid(w,i.treated())||i.treated().isBefore(i.opened()))||i.recovered()==null&&(!sick.add(i.person())||!w.date().isBefore(i.due()))||i.recovered()!=null&&(!valid(w,i.recovered())||i.recovered().isBefore(i.due())))throw new IllegalStateException("健康事件错误");}
        Map<Long,Finance.Entry> costs=new HashMap<>();for(Finance.Entry f:w.journal)if(f.type()==Finance.Type.LIFE_COST)costs.put(f.id(),f);
        for(LifeCost c:w.lifeCosts){Finance.Entry f=costs.remove(c.journalId());if(c.id()<=0||!used.add(c.id())||c.kind()==null||!valid(w,c.date())||c.amount()<=0||f==null||f.ownerId()!=c.owner()||!f.date().equals(c.date())||-f.cashDelta()+f.arrearsDelta()!=c.amount())throw new IllegalStateException("生活事件账目不符");}
        if(!costs.isEmpty())throw new IllegalStateException("生活支出缺事件");
        Set<Long> jobs=new HashSet<>();
        for(var e:w.jobs.entrySet()){Job j=e.getValue();if(e.getKey()!=j.id()||j.id()<=0||!used.add(j.id())||!w.persons.containsKey(j.person())||j.occupation()==null||!valid(w,j.submitted())||!j.submitted().plusDays(7).equals(j.due())||j.status()==null||j.status()==JobStatus.PENDING&&(j.decided()!=null||!jobs.add(j.person())||!w.date().isBefore(j.due()))||j.status()!=JobStatus.PENDING&&(!valid(w,j.decided())||j.decided().isBefore(j.submitted())))throw new IllegalStateException("私人职业申请错误");}
    }
    private static boolean valid(World w,LocalDate d){return d!=null&&!d.isBefore(w.familyStarted)&&!d.isAfter(w.date());}
}
