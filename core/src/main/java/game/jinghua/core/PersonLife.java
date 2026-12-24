package game.jinghua.core;

import java.time.*;
import java.util.*;
import static game.jinghua.core.World.*;

/** Daily life rules. No wages, promotions, policy or economic transactions in this module. */
public final class PersonLife {
    private PersonLife(){}
    public enum Education {
        SECONDARY("中学",15,0), VOCATIONAL("职业院校",18,1), BACHELOR("本科",21,2), MASTER("硕士",24,3), DOCTOR("博士",27,4),
        PRESCHOOL("学龄前",0,-3), PRIMARY("小学",6,-2), LOWER_SECONDARY("初中",12,-1);
        public final String label; public final int minAge,level;
        Education(String label,int minAge,int level){this.label=label;this.minAge=minAge;this.level=level;}
    }
    public enum Background {
        WORKER("工人家庭"), RURAL("农村家庭"), PROFESSIONAL("知识分子家庭"), BUSINESS("经营者家庭"), PUBLIC_SERVICE("公职家庭");
        public final String label; Background(String label){this.label=label;}
    }
    public enum Trait {
        DILIGENT("勤奋"), SOCIABLE("外向"), RESERVED("内敛"), PRAGMATIC("务实"), REFLECTIVE("好学"), STEADY("沉稳");
        public final String label; Trait(String label){this.label=label;}
    }
    public enum Occupation {
        OFFICE("企业职员"), TECHNICIAN("技术人员"), TEACHER("教师"), INDEPENDENT("自由职业者"), JOBSEEKER("待业"), RETIRED("退休"), PUBLIC_POST("组织任职"), CHILD("幼儿"), STUDENT("学生");
        public final String label; Occupation(String label){this.label=label;}
    }
    public enum Action {
        NONE("未行动"), WORK("工作"), STUDY("学习"), REST("休息"), EXERCISE("锻炼"), SOCIALIZE("社交"), FAMILY("陪伴家人");
        public final String label; Action(String label){this.label=label;}
    }
    public record Setup(Education education,Background background,Trait trait,Occupation occupation,boolean withParents){}
    public record Career(LocalDate since,Occupation occupation,long positionId){}
    public record Profile(Education education, Background background, Trait trait, Occupation occupation,
                          int knowledge,int administration,int communication,int discipline,int resilience,
                          int health,int energy,int stress,int mood,
                          long workDays,long studyDays,long exerciseDays,long socialDays,long familyDays,
                          Action lastAction, List<Career> career) {
        public Profile {career=Collections.unmodifiableList(new ArrayList<>(career));}
    }
    public static Setup defaultSetup(int age){
        return new Setup(age>=21?Education.BACHELOR:Education.SECONDARY,Background.WORKER,Trait.PRAGMATIC,Occupation.OFFICE,true);
    }
    static void validateSetup(Setup s,int age){
        if(s==null||s.education()==null||s.background()==null||s.trait()==null||s.occupation()==null||age<s.education().minAge||s.education().level<0||s.occupation()==Occupation.PUBLIC_POST||s.occupation()==Occupation.CHILD||s.occupation()==Occupation.STUDENT||s.occupation()==Occupation.RETIRED && age<60)
            throw new IllegalArgumentException("教育、年龄、职业组合不合法");
    }
    private static int clamp(int v){return Math.max(0,Math.min(100,v));}
    private static int affinity(int v){return Math.max(-100,Math.min(100,v));}
    private static int addSkill(int v,long days,int interval){return v<100 && days%Math.max(1,interval+v/20)==0?v+1:v;}
    private static Random random(World w,long id,long salt){return new Random(w.seed()^Long.rotateLeft(id*0x9E3779B97F4A7C15L,17)^w.date().toEpochDay()*0xD1B54A32D192ED03L^salt);}
    public static Education[] adultEducation(){return new Education[]{Education.SECONDARY,Education.VOCATIONAL,Education.BACHELOR,Education.MASTER,Education.DOCTOR};}
    static void initialize(World w,Setup setup){
        Map<Long,Long> posts=new HashMap<>();
        for(Position p:w.positions.values())if(p.occupantId()!=0)posts.put(p.occupantId(),p.id());
        for(Person p:w.persons.values()){
            Random rng=random(w,p.id(),12345L);
            int age=p.age(w.date());
            Education education;
            Background background;
            Trait trait;
            Occupation occ;
            long post=posts.getOrDefault(p.id(),0L);
            if(p.id()==w.playerId() && setup!=null){
                education=setup.education();background=setup.background();trait=setup.trait();occ=setup.occupation();
            }else{
                Education[] levels=adultEducation();int max=0;
                for(int i=0;i<levels.length;i++)if(age>=levels[i].minAge)max=i;
                education=levels[rng.nextInt(max+1)];
                background=Background.values()[rng.nextInt(Background.values().length)];
                trait=Trait.values()[rng.nextInt(Trait.values().length)];
                occ=post!=0?Occupation.PUBLIC_POST:age>=66?Occupation.RETIRED:Occupation.values()[rng.nextInt(5)];
            }
            if(post!=0)occ=Occupation.PUBLIC_POST;
            int knowledge=clamp(25+education.level*8+rng.nextInt(19));
            int admin=clamp(25+rng.nextInt(22)+(post!=0?15:0));
            int communication=35+rng.nextInt(25)+(trait==Trait.SOCIABLE?10:0);
            int discipline=35+rng.nextInt(25)+(trait==Trait.DILIGENT?10:0);
            int resilience=40+rng.nextInt(25)+(trait==Trait.STEADY?8:0);
            w.profiles.put(p.id(),new Profile(education,background,trait,occ,knowledge,admin,communication,discipline,resilience,
                78+rng.nextInt(19),78,20,70,0,0,0,0,0,Action.NONE,Collections.singletonList(new Career(w.date(),occ,post))));
        }
    }
    static void validate(World w,long personId,Profile p){
        if(p==null||p.education()==null||p.background()==null||p.trait()==null||p.occupation()==null||p.lastAction()==null||p.career().isEmpty())throw new IllegalStateException("无效人物档案");
        for(int v:new int[]{p.knowledge(),p.administration(),p.communication(),p.discipline(),p.resilience(),p.health(),p.energy(),p.stress(),p.mood()})if(v<0||v>100)throw new IllegalStateException("人物属性越界");
        for(long v:new long[]{p.workDays(),p.studyDays(),p.exerciseDays(),p.socialDays(),p.familyDays()})if(v<0)throw new IllegalStateException("行动统计为负");
        LocalDate prev=LocalDate.MIN;
        for(Career c:p.career()){
            if(c.since()==null||c.since().isBefore(prev)||c.since().isAfter(w.date())||c.occupation()==null||c.positionId()!=0&&!w.positions.containsKey(c.positionId())||((c.occupation()==Occupation.PUBLIC_POST)!=(c.positionId()!=0)))throw new IllegalStateException("职业履历无效");
            prev=c.since();
        }
        Career current=p.career().get(p.career().size()-1);
        if(current.occupation()!=p.occupation()||current.positionId()!=0&&w.positions.get(current.positionId()).occupantId()!=personId)throw new IllegalStateException("当前职业与岗位不一致");
        for(Position pos:w.positions.values())if(pos.occupantId()==personId && pos.id()!=current.positionId())throw new IllegalStateException("任职缺失");
        if(p.education().minAge>w.persons.get(personId).age(w.date()))throw new IllegalStateException("教育年龄不符");
    }
    public static String occupationName(World w,long id){
        Profile p=w.profile(id);return p.occupation()==Occupation.PUBLIC_POST?w.positionName(id):p.occupation().label;
    }
    public static List<Person> household(World w,long id){
        Person p=w.persons().get(id);if(p==null)return Collections.emptyList();
        List<Person> result=new ArrayList<>();for(Person other:w.persons().values())if(other.householdId()==p.householdId()&&other.id()!=id)result.add(other);return result;
    }
    public static List<Person> socialTargets(World w,long id){
        Person p=w.persons().get(id);List<Person> result=new ArrayList<>();if(p==null)return result;
        for(Person other:w.persons().values())if(other.id()!=id&&other.regionId()==p.regionId()&&(other.age(w.date())>=18)==(p.age(w.date())>=18))result.add(other);
        return result;
    }
    public static String blocked(World w,long id,Action a,long target){
        Profile p=w.profile(id);Person person=w.persons().get(id);
        if(p==null||a==null||a==Action.NONE)return "行动无效";
        if(a==Action.WORK&&(p.occupation()==Occupation.JOBSEEKER||p.occupation()==Occupation.RETIRED||FamilyLife.dependent(w,id)||person.age(w.date())<18))return "当前没有在职工作";
        if((a==Action.WORK||a==Action.STUDY||a==Action.EXERCISE)&&p.energy()<20)return "精力不足，需要休息";
        if((a==Action.WORK||a==Action.EXERCISE)&&p.health()<25)return "健康状态较差，需要休息";
        if(a==Action.SOCIALIZE){
            Person other=w.persons().get(target);
            if(other==null||other.id()==id||other.regionId()!=person.regionId()||(other.age(w.date())>=18)!=(person.age(w.date())>=18))return "请选择同地区的其他人物";
            if(p.energy()<10)return "精力不足";
        }else if(a==Action.FAMILY){
            if(household(w,id).isEmpty())return "没有同住家庭成员";
            if(p.energy()<10)return "精力不足";
            if(target!=0 && household(w,id).stream().noneMatch(x->x.id()==target))return "对方不是同住家庭成员";
        }else if(target!=0)return "该行动不支持指定对象";
        return null;
    }
    private record Choice(Action action,long target){}
    private static Choice choose(World w,Person person){
        Profile p=w.profile(person.id());Random rng=random(w,person.id(),777);
        if(p.energy()<34||p.health()<45||p.stress()>76)return new Choice(Action.REST,0);
        int roll=rng.nextInt(100);
        if(p.occupation()==Occupation.CHILD)return new Choice(roll<45&&!household(w,person.id()).isEmpty()?Action.FAMILY:Action.REST,0);
        if(p.occupation()==Occupation.STUDENT){
            boolean school=w.date().getDayOfWeek()!=DayOfWeek.SATURDAY&&w.date().getDayOfWeek()!=DayOfWeek.SUNDAY;
            return new Choice(school&&roll<75?Action.STUDY:Action.REST,0);
        }
        boolean weekend=w.date().getDayOfWeek()==DayOfWeek.SATURDAY||w.date().getDayOfWeek()==DayOfWeek.SUNDAY;
        if(person.id()==w.playerId()&&w.guide.schedule()!=PlayGuide.Schedule.ORIGINAL){
            var schedule=w.guide.schedule();
            int workChance=schedule==PlayGuide.Schedule.EARNINGS?90:schedule==PlayGuide.Schedule.LEARNING?55:60;
            if(!weekend&&roll<workChance&&blocked(w,person.id(),Action.WORK,0)==null)return new Choice(Action.WORK,0);
            if(schedule==PlayGuide.Schedule.LEARNING&&blocked(w,person.id(),Action.STUDY,0)==null&&roll<88)return new Choice(Action.STUDY,0);
            if(schedule==PlayGuide.Schedule.RELATIONSHIPS){
                if(roll<65&&blocked(w,person.id(),Action.FAMILY,0)==null)return new Choice(Action.FAMILY,0);
                var targets=socialTargets(w,person.id());
                if(!targets.isEmpty()){long target=targets.get(rng.nextInt(targets.size())).id();if(blocked(w,person.id(),Action.SOCIALIZE,target)==null)return new Choice(Action.SOCIALIZE,target);}
            }
        }
        if(!weekend && roll<(p.trait()==Trait.DILIGENT?65:53) && blocked(w,person.id(),Action.WORK,0)==null)return new Choice(Action.WORK,0);
        if(roll<22 && blocked(w,person.id(),Action.EXERCISE,0)==null)return new Choice(Action.EXERCISE,0);
        if(roll<46 && blocked(w,person.id(),Action.STUDY,0)==null)return new Choice(Action.STUDY,0);
        if(roll<65 && blocked(w,person.id(),Action.FAMILY,0)==null)return new Choice(Action.FAMILY,0);
        if(roll<(p.trait()==Trait.SOCIABLE?91:81)){
            List<Person> targets=socialTargets(w,person.id());if(!targets.isEmpty()){long target=targets.get(rng.nextInt(targets.size())).id();if(blocked(w,person.id(),Action.SOCIALIZE,target)==null)return new Choice(Action.SOCIALIZE,target);}
        }
        return new Choice(Action.REST,0);
    }
    /** Called once per day after calendar advances; manual action affects only player's own action. */
    static void day(World w,Action manual,long target){
        Map<Long,Map<Long,Relationship>> index=new HashMap<>();
        for(Relationship r:w.relationships.values())index.computeIfAbsent(r.fromId(),v->new HashMap<>()).put(r.toId(),r);
        for(Person person:w.persons.values()){
            boolean player=person.id()==w.playerId();
            Choice c=player&&manual!=null?new Choice(manual,target):choose(w,person);
            apply(w,person,c,index,player&&manual!=null);
        }
    }
    private static void apply(World w,Person person,Choice choice,Map<Long,Map<Long,Relationship>> index,boolean log){
        Profile p=w.profile(person.id());Action a=choice.action;long target=choice.target;
        int k=p.knowledge(),ad=p.administration(),co=p.communication(),di=p.discipline(),re=p.resilience(),
            h=p.health(),e=p.energy(),s=p.stress(),m=p.mood();
        long work=p.workDays(),study=p.studyDays(),exercise=p.exerciseDays(),social=p.socialDays(),family=p.familyDays();
        switch(a){
            case WORK -> {work++; e-=18;s+=8;m-=2;ad=addSkill(ad,work,8);di=addSkill(di,work,10);}
            case STUDY -> {study++;e-=13;s+=4;k=addSkill(k,study,4);di=addSkill(di,study,12);}
            case REST -> {e+=30;s-=15;m+=5;h+=2;}
            case EXERCISE -> {exercise++;e-=9;s-=9;m+=4;h+=2;re=addSkill(re,exercise,8);}
            case SOCIALIZE -> {social++;e-=8;s-=3;m+=3;co=addSkill(co,social,6);interact(w,person.id(),target,index,false);}
            case FAMILY -> {family++;e-=4;s-=7;m+=5;for(Person q:household(w,person.id()))if(target==0||q.id()==target)interact(w,person.id(),q.id(),index,true);}
            default -> throw new IllegalStateException("无行动");
        }
        if(s>=80)h-=2;
        if(e<15)m-=3;
        // Daily ordinary recovery; stressful choices remain net consumers.
        e+=6;s-=2;
        Profile next=new Profile(p.education(),p.background(),p.trait(),p.occupation(),k,ad,co,di,re,clamp(h),clamp(e),clamp(s),clamp(m),work,study,exercise,social,family,a,p.career());
        w.profiles.put(person.id(),next);
        if(log)w.log(EventKind.PERSONAL_ACTION,person.id(),person.name()+"：完成"+a.label+(target==0?"":"（"+w.persons.get(target).name()+"）")+"。精力 "+p.energy()+"→"+next.energy()+"，压力 "+p.stress()+"→"+next.stress()+"。");
        if(person.id()==w.playerId()&&(k!=p.knowledge()||ad!=p.administration()||co!=p.communication()||di!=p.discipline()||re!=p.resilience()))
            w.log(EventKind.MILESTONE,person.id(),person.name()+"通过日常实践提升了能力。");
    }
    private static void interact(World w,long a,long b,Map<Long,Map<Long,Relationship>> index,boolean family){
        // Actor and receiver react differently; a high-stress receiver may not welcome contact.
        shift(w,a,b,index, family?3:2,1);
        Profile receiver=w.profile(b);
        shift(w,b,a,index,receiver.stress()>75?-1:family?2:1,receiver.stress()>75?0:1);
    }
    private static void shift(World w,long a,long b,Map<Long,Map<Long,Relationship>> index,int af,int trust){
        Map<Long,Relationship> outgoing=index.computeIfAbsent(a,v->new HashMap<>());
        Relationship old=outgoing.get(b);
        long id=old==null?w.allocate():old.id();
        int newAf=affinity((old==null?0:old.affinity())+af);
        int newTrust=clamp((old==null?20:old.trust())+trust);
        String kind=old==null?"认识":old.kind();
        if(kind.equals("认识")&&newAf>=45&&newTrust>=50)kind="朋友";
        if(kind.equals("朋友")&&(newAf<25||newTrust<30))kind="认识";
        Relationship updated=new Relationship(id,a,b,kind,newAf,newTrust,w.date(),old==null?1:old.interactions()+1);
        outgoing.put(b,updated);w.relationships.put(id,updated);
    }
    static void changeEducation(World w,long id,Education education){
        Profile p=w.profile(id);w.profiles.put(id,new Profile(education,p.background(),p.trait(),p.occupation(),p.knowledge(),p.administration(),p.communication(),p.discipline(),p.resilience(),p.health(),p.energy(),p.stress(),p.mood(),p.workDays(),p.studyDays(),p.exerciseDays(),p.socialDays(),p.familyDays(),p.lastAction(),p.career()));
    }
    static void lifeEffect(World w,long id,int health,int energy,int stress,int mood){
        Profile p=w.profile(id);w.profiles.put(id,new Profile(p.education(),p.background(),p.trait(),p.occupation(),p.knowledge(),p.administration(),p.communication(),p.discipline(),p.resilience(),clamp(p.health()+health),clamp(p.energy()+energy),clamp(p.stress()+stress),clamp(p.mood()+mood),p.workDays(),p.studyDays(),p.exerciseDays(),p.socialDays(),p.familyDays(),p.lastAction(),p.career()));
    }
    static void changeOccupation(World w,long id,Occupation occupation,long position){
        Profile p=w.profile(id);List<Career> history=new ArrayList<>(p.career());
        history.add(new Career(w.date(),occupation,position));
        w.profiles.put(id,new Profile(p.education(),p.background(),p.trait(),occupation,p.knowledge(),p.administration(),p.communication(),p.discipline(),p.resilience(),p.health(),p.energy(),p.stress(),p.mood(),p.workDays(),p.studyDays(),p.exerciseDays(),p.socialDays(),p.familyDays(),p.lastAction(),history));
    }
    /** Official contact is distinct from a private social action and may cross residential regions. */
    static void professionalContact(World w,long worker,long supervisor,int performance){
        if(worker==supervisor||!w.persons.containsKey(worker)||!w.persons.containsKey(supervisor))return;
        Map<Long,Map<Long,Relationship>> index=new HashMap<>();
        for(Relationship r:w.relationships.values())if((r.fromId()==worker&&r.toId()==supervisor)||(r.fromId()==supervisor&&r.toId()==worker))
            index.computeIfAbsent(r.fromId(),x->new HashMap<>()).put(r.toId(),r);
        for(long from:new long[]{worker,supervisor}){
            long to=from==worker?supervisor:worker;
            Map<Long,Relationship> outgoing=index.computeIfAbsent(from,x->new HashMap<>());
            if(!outgoing.containsKey(to)){
                long id=w.allocate();Relationship r=new Relationship(id,from,to,"工作关系",5,35,w.date(),0);
                w.relationships.put(id,r);outgoing.put(to,r);
            }
        }
        shift(w,worker,supervisor,index,1,1);
        shift(w,supervisor,worker,index,performance>=55?1:0,performance>=55?2:0);
    }
    static void budgetEffect(World w,long id,Finance.Budget b){
        if(b==Finance.Budget.NORMAL)return;
        Profile p=w.profile(id);int mood=b==Finance.Budget.FRUGAL?-1:1,stress=b==Finance.Budget.COMFORT?-1:0;
        w.profiles.put(id,new Profile(p.education(),p.background(),p.trait(),p.occupation(),p.knowledge(),p.administration(),p.communication(),p.discipline(),p.resilience(),p.health(),p.energy(),clamp(p.stress()+stress),clamp(p.mood()+mood),p.workDays(),p.studyDays(),p.exerciseDays(),p.socialDays(),p.familyDays(),p.lastAction(),p.career()));
    }
    static void financialPressure(World w,long id,boolean strained){
        Profile p=w.profile(id);
        if(!strained)return;
        w.profiles.put(id,new Profile(p.education(),p.background(),p.trait(),p.occupation(),p.knowledge(),p.administration(),p.communication(),p.discipline(),p.resilience(),p.health(),p.energy(),clamp(p.stress()+12),clamp(p.mood()-8),p.workDays(),p.studyDays(),p.exerciseDays(),p.socialDays(),p.familyDays(),p.lastAction(),p.career()));
    }
    static void month(World w){
        for(Relationship r:new ArrayList<>(w.relationships.values())){
            if(r.kind().equals("认识")||r.kind().equals("朋友")||r.kind().equals("工作关系")){
                if(ChronoUnitDays.between(r.lastContact(),w.date())>=30){
                    int af=r.affinity()>0?r.affinity()-1:r.affinity()<0?r.affinity()+1:0;
                    int trust=Math.max(0,r.trust()-1);
                    String kind=r.kind().equals("朋友")&&(af<25||trust<30)?"认识":r.kind();
                    w.relationships.put(r.id(),new Relationship(r.id(),r.fromId(),r.toId(),kind,af,trust,r.lastContact(),r.interactions()));
                }
            }
        }
    }
    private static final class ChronoUnitDays {static long between(LocalDate a,LocalDate b){return b.toEpochDay()-a.toEpochDay();}}
}
