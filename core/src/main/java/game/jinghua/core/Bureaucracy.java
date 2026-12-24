package game.jinghua.core;

import java.time.LocalDate;
import java.util.*;
import static game.jinghua.core.World.*;
import static game.jinghua.core.PersonLife.*;

/** Appointment-based civil service. Position, personal grade and legal permissions are independent. */
public final class Bureaucracy {
    private Bureaucracy(){}
    public enum Rank {
        NONE("无行政职级"), CLERK("科员级"), SECTION_DEPUTY("副科级"), SECTION("正科级"),
        COUNTY_DEPUTY("副处级"), COUNTY("正处级"), BUREAU_DEPUTY("副厅级"), BUREAU("正厅级"),
        PROVINCE_DEPUTY("副部级"), PROVINCE("正部级"), STATE_DEPUTY("副国家级"), STATE("正国家级");
        public final String label;Rank(String label){this.label=label;}
    }
    public enum Role {STAFF,DEPUTY,CHIEF}
    public enum Identity {
        CIVILIAN("普通公民"), CIVIL_SERVICE("公职干部"), PARTY("党务人员"), INSTITUTION("事业单位人员"),
        ENTERPRISE("企业任职人员"), RETIRED("退休人员");
        public final String label;Identity(String label){this.label=label;}
    }
    public enum Permission {
        EXECUTE("执行岗位职责"), REPORT("提交工作报告"), COORDINATE("协调本机构工作"),
        REVIEW("查看下属考核"), RECOMMEND("提出人事推荐");
        public final String label;Permission(String label){this.label=label;}
    }
    public enum TaskStatus {OPEN,COMPLETED,EXPIRED,CANCELLED}
    public enum OpeningStatus {OPEN,SELECTED,NO_CANDIDATE,CANCELLED}
    public enum ApplicationStatus {PENDING,SELECTED,REJECTED,WITHDRAWN}
    public record Rule(long positionId,Rank requiredRank,Role role,Education minEducation){}
    public record Cadre(long personId,Rank grade,long serviceDays,long positionDays,int monthDays,int monthWorkDays,
                        int evaluation,int trust,int poorMonths,int yearScoreSum,int yearReviews){}
    public record Task(long id,long positionId,long assignee,LocalDate opened,LocalDate due,
                       String title,int required,int progress,TaskStatus status){}
    public record Score(long personId,int merit,int workRecord,int seniority,int trust,int recommendation,int variation,int politics){
        public int total(){return Math.max(0,Math.min(110,merit+workRecord+seniority+trust+recommendation+variation+politics));}
    }
    public record Opening(long id,long positionId,LocalDate opened,LocalDate deadline,OpeningStatus status,
                          long recommendedId,long winnerId,int candidateCount,List<Score> top){
        public Opening {top=Collections.unmodifiableList(new ArrayList<>(top));}
    }
    public record Application(long id,long openingId,long personId,LocalDate submitted,LocalDate decided,
                              ApplicationStatus status,int score,int winnerScore,String reason){}
    public record AnnualReview(long id,long personId,int year,int score,int months,String rating){}
    private static Rank chiefRank(RegionKind r){return switch(r){
        case COUNTRY->Rank.STATE;case PROVINCE->Rank.PROVINCE;case CITY->Rank.BUREAU;case COUNTY->Rank.COUNTY;case TOWNSHIP->Rank.SECTION;
    };}
    private static String chiefName(RegionKind r){return switch(r){
        case COUNTRY->"行政院长";case PROVINCE->"省行政长官";case CITY->"市行政长官";case COUNTY->"县行政长官";case TOWNSHIP->"镇行政长官";
    };}
    public static long currentPosition(World w,long id){
        Profile p=w.profile(id);if(p==null)return 0;return p.career().get(p.career().size()-1).positionId();
    }
    public static Identity identity(World w,long id){
        long pos=currentPosition(w,id);if(pos==0)return w.profile(id).occupation()==Occupation.RETIRED?Identity.RETIRED:Identity.CIVILIAN;
        return switch(w.organizations.get(w.positions.get(pos).organizationId()).kind()){
            case GOVERNMENT->Identity.CIVIL_SERVICE;case PARTY->Identity.PARTY;case ENTERPRISE->Identity.ENTERPRISE;case INSTITUTION->Identity.INSTITUTION;
        };
    }
    public static Set<Permission> permissions(World w,long id){
        Rule r=w.rules.get(currentPosition(w,id));if(r==null)return Collections.emptySet();
        if(r.role()==Role.STAFF)return EnumSet.of(Permission.EXECUTE,Permission.REPORT);
        return EnumSet.allOf(Permission.class);
    }
    public static boolean canReview(World w,long actor,long targetPosition){
        Rule source=w.rules.get(currentPosition(w,actor)),target=w.rules.get(targetPosition);
        if(source==null||target==null||source.role()==Role.STAFF||target.requiredRank().ordinal()>=source.requiredRank().ordinal())return false;
        Organization own=w.organizations.get(w.positions.get(source.positionId()).organizationId());
        Organization dest=w.organizations.get(w.positions.get(targetPosition).organizationId());
        return own.id()==dest.id()||source.role()==Role.CHIEF&&dest.parentId()==own.id();
    }
    static void initialize(World w){
        // Keep every old post ID; add a deputy to each government institution.
        for(Organization o:w.organizations.values()){
            if(o.kind()!=OrgKind.GOVERNMENT)continue;
            RegionKind kind=w.regions.get(o.regionId()).kind();Rank head=chiefRank(kind);
            List<Position> existing=new ArrayList<>();
            for(Position p:w.positions.values())if(p.organizationId()==o.id())existing.add(p);
            for(Position p:existing){
                boolean lead=!p.name().equals("事务专员");Rank rank=lead?head:Rank.CLERK;
                w.rules.put(p.id(),new Rule(p.id(),rank,lead?Role.CHIEF:Role.STAFF,lead?Education.BACHELOR:Education.VOCATIONAL));
                if(lead)w.positions.put(p.id(),new Position(p.id(),chiefName(kind),o.id(),p.occupantId()));
            }
            long pos=w.allocate();
            w.positions.put(pos,new Position(pos,"副"+chiefName(kind),o.id(),0));
            Rank rank=Rank.values()[head.ordinal()-1];
            w.rules.put(pos,new Rule(pos,rank,Role.DEPUTY,rank.ordinal()>=Rank.BUREAU_DEPUTY.ordinal()?Education.BACHELOR:Education.VOCATIONAL));
        }
        for(Person p:w.persons.values()){
            Rule rule=w.rules.get(currentPosition(w,p.id()));Rank grade=rule==null?Rank.NONE:rule.requiredRank();
            w.cadres.put(p.id(),new Cadre(p.id(),grade,0,0,0,0,60,rule==null?50:65,0,0,0));
        }
        for(Position p:w.positions.values())if(p.occupantId()!=0&&w.rules.containsKey(p.id()))startTask(w,p);
        openVacancies(w);
    }
    private static void startTask(World w,Position pos){
        if(!w.rules.containsKey(pos.id())||pos.occupantId()==0)return;
        LocalDate due=w.date().withDayOfMonth(1).plusMonths(1);
        int days=(int)(due.toEpochDay()-w.date().toEpochDay());
        Rule rule=w.rules.get(pos.id());
        String title=switch(rule.role()){case STAFF->"办理日常行政事务与档案报告";case DEPUTY->"协调重点工作与审核进度";case CHIEF->"组织行政工作与落实上级部署";};
        int required=Math.max(4,(days*(rule.role()==Role.STAFF?30:rule.role()==Role.DEPUTY?34:38)+29)/30);
        w.tasks.put(pos.id(),new Task(w.allocate(),pos.id(),pos.occupantId(),w.date(),due,title,required,0,TaskStatus.OPEN));
    }
    private static void archiveTask(World w,long post,boolean cancel){
        Task t=w.tasks.remove(post);if(t==null)return;
        TaskStatus status=cancel?TaskStatus.CANCELLED:t.progress()>=t.required()?TaskStatus.COMPLETED:TaskStatus.EXPIRED;
        w.taskHistory.add(new Task(t.id(),t.positionId(),t.assignee(),t.opened(),t.due(),t.title(),t.required(),t.progress(),status));
    }
    private static void openVacancies(World w){
        Set<Long> open=new HashSet<>();for(Opening o:w.openings.values())if(o.status()==OpeningStatus.OPEN)open.add(o.positionId());
        for(Rule rule:w.rules.values()){
            Position pos=w.positions.get(rule.positionId());
            if(pos.occupantId()!=0||open.contains(pos.id()))continue;
            long id=w.allocate();w.openings.put(id,new Opening(id,pos.id(),w.date(),w.date().plusDays(30),OpeningStatus.OPEN,0,0,0,Collections.emptyList()));
        }
    }
    public static List<Opening> activeOpenings(World w){
        List<Opening> list=new ArrayList<>();for(Opening o:w.openings.values())if(o.status()==OpeningStatus.OPEN)list.add(o);return list;
    }
    public static String eligibility(World w,long person,Opening opening){
        if(opening==null||opening.status()!=OpeningStatus.OPEN||w.date().isAfter(opening.deadline()))return "选拔已结束";
        Position target=w.positions.get(opening.positionId());Rule rule=w.rules.get(opening.positionId());
        Person p=w.persons.get(person);
        if(p==null||target==null||rule==null||target.occupantId()!=0)return "岗位不再空缺";
        Profile profile=w.profile(person);Cadre c=w.cadres.get(person);
        if(p.age(w.date())<18||FamilyLife.dependent(w,person))return "未达到就业年龄或仍在校";
        if(p.age(opening.deadline())>=65||profile.occupation()==Occupation.RETIRED)return "已达退休条件";
        if(profile.education().level<rule.minEducation().level)return "学历未达到要求";
        if(profile.knowledge()<30)return "基础知识不足";
        String hold=Integrity.promotionBlock(w,person);if(hold!=null)return hold;
        Rule current=w.rules.get(currentPosition(w,person));
        Organization dest=w.organizations.get(target.organizationId());Region region=w.regions.get(dest.regionId());
        if(current==null){
            if(rule.requiredRank()!=Rank.CLERK)return "仅可参加入职选拔";
            if(p.age(opening.deadline())>45)return "超过初次入职年龄上限";
            if(region.id()!=p.regionId()&&region.parentId()!=p.regionId())return "初次入职仅限本县及所属乡镇";
        }else{
            if(current.positionId()==target.id())return "已担任该岗位";
            if(c.positionDays()+Math.max(0,opening.deadline().toEpochDay()-w.date().toEpochDay())<90)return "截至选拔日任职仍不足90日";
            if(rule.requiredRank().ordinal()>c.grade().ordinal()+1)return "不得越级晋升";
            if(rule.requiredRank().ordinal()>c.grade().ordinal()&&c.evaluation()<55)return "近期考核未达晋升要求";
        }
        return null;
    }
    public static Application pending(World w){
        for(Application a:w.applications.values())if(a.personId()==w.playerId()&&a.status()==ApplicationStatus.PENDING)return a;return null;
    }
    public static void apply(World w,long openingId){
        Opening o=w.openings.get(openingId);
        if(pending(w)!=null)throw new IllegalArgumentException("已有待决申请");
        String reason=eligibility(w,w.playerId(),o);
        if(reason!=null||!w.date().isBefore(o.deadline()))throw new IllegalArgumentException(reason==null?"报名截止":reason);
        long id=w.allocate();w.applications.put(id,new Application(id,openingId,w.playerId(),w.date(),null,ApplicationStatus.PENDING,-1,-1,"等待组织选拔"));
        w.log(EventKind.PERSONNEL,w.playerId(),"已报名："+w.positions.get(o.positionId()).name()+"，等待组织选拔。");w.validate();
    }
    public static void withdraw(World w){
        Application a=pending(w);if(a==null)throw new IllegalArgumentException("暂无待决申请");
        w.applications.put(a.id(),new Application(a.id(),a.openingId(),a.personId(),a.submitted(),w.date(),ApplicationStatus.WITHDRAWN,-1,-1,"主动撤回"));w.validate();
    }
    public static List<Person> recommendationCandidates(World w,long openingId){
        Opening o=w.openings.get(openingId);List<Person> list=new ArrayList<>();
        if(o==null||o.recommendedId()!=0||!canReview(w,w.playerId(),o.positionId()))return list;
        for(Person p:w.persons.values())if(p.id()!=w.playerId()&&!Integrity.familyConflict(w,w.playerId(),p.id())&&eligibility(w,p.id(),o)==null)list.add(p);
        return list;
    }
    public static void recommend(World w,long openingId,long nominee){
        Opening o=w.openings.get(openingId);
        if(o==null||o.recommendedId()!=0||!canReview(w,w.playerId(),o.positionId())||nominee==w.playerId()||Integrity.familyConflict(w,w.playerId(),nominee)||eligibility(w,nominee,o)!=null||!w.date().isBefore(o.deadline()))
            throw new IllegalArgumentException("没有推荐权限、候选人不符合条件或选拔已截止");
        w.openings.put(o.id(),new Opening(o.id(),o.positionId(),o.opened(),o.deadline(),o.status(),nominee,0,0,Collections.emptyList()));
        w.log(EventKind.PERSONNEL,w.playerId(),"已向组织推荐 "+w.persons.get(nominee).name()+"；推荐并非任命。");w.validate();
    }
    private static Score evaluate(World w,long person,Opening o){
        Profile p=w.profile(person);Cadre c=w.cadres.get(person);boolean entry=!w.rules.containsKey(currentPosition(w,person));
        int merit=entry?(p.knowledge()*35+p.administration()*20+p.discipline()*20)/100+p.education().level*5:
            (p.administration()*25+p.knowledge()*12+p.communication()*13)/100;
        int record=entry?0:c.evaluation()*28/100;
        int seniority=entry?(int)Math.min(8,p.workDays()/60):(int)Math.min(12,c.serviceDays()/90);
        long authority=appointingAuthority(w,o.positionId());if(Integrity.familyConflict(w,authority,person))authority=0;int trust=c.trust()*10/100;
        if(authority!=0&&authority!=person)for(Relationship r:w.relationships.values())if(r.fromId()==authority&&r.toId()==person){trust=(c.trust()+r.trust())/20;break;}
        int recommendation=o.recommendedId()==person?5:0;
        int variation=new Random(w.seed()^o.id()*0x9E3779B97F4A7C15L^person*0xD1B54A32D192ED03L).nextInt(11)-5;
        return new Score(person,merit,record,seniority,trust,recommendation,variation,Politics.appointmentModifier(w,person,authority));
    }
    public static long appointingAuthority(World w,long position){
        Position pos=w.positions.get(position);Rule target=w.rules.get(position);if(pos==null||target==null)return 0;
        Organization org=w.organizations.get(pos.organizationId());
        long authorityOrg=target.role()==Role.CHIEF?org.parentId():org.id();
        if(authorityOrg==0)return 0; // collective central appointment, no single NPC
        for(Position p:w.positions.values()){
            Rule r=w.rules.get(p.id());if(p.organizationId()==authorityOrg&&r!=null&&r.role()==Role.CHIEF)return p.occupantId();
        }
        return 0;
    }
    public static String authorityName(World w,long position){
        long authority=appointingAuthority(w,position);return authority==0?"上级组织集体选拔":w.persons.get(authority).name()+"（任命机关代表）";
    }
    static void day(World w){
        for(Person p:w.persons.values()){
            long id=p.id(),post=currentPosition(w,id);Rule rule=w.rules.get(post);if(rule==null)continue;
            Cadre c=w.cadres.get(id);boolean work=w.profile(id).lastAction()==Action.WORK;
            w.cadres.put(id,new Cadre(id,c.grade(),c.serviceDays()+1,c.positionDays()+1,c.monthDays()+1,c.monthWorkDays()+(work?1:0),c.evaluation(),c.trust(),c.poorMonths(),c.yearScoreSum(),c.yearReviews()));
            if(work){
                if((c.monthWorkDays()+1)%5==0){
                    long supervisor=appointingAuthority(w,post);
                    if(supervisor!=0)PersonLife.professionalContact(w,id,supervisor,c.evaluation());
                }
                Task t=w.tasks.get(post);if(t!=null){
                    int progress=Math.min(t.required(),t.progress()+1+w.profile(id).administration()/25);
                    w.tasks.put(post,new Task(t.id(),t.positionId(),t.assignee(),t.opened(),t.due(),t.title(),t.required(),progress,TaskStatus.OPEN));
                }
            }
        }
    }
    static void month(World w){
        for(Position pos:new ArrayList<>(w.positions.values())){
            if(!w.rules.containsKey(pos.id())||pos.occupantId()==0)continue;
            long id=pos.occupantId();Cadre c=w.cadres.get(id);Task t=w.tasks.get(pos.id());
            int evaluation=c.evaluation(),trust=c.trust(),poor=c.poorMonths(),sum=c.yearScoreSum(),reviews=c.yearReviews();
            if(c.monthDays()>=10&&t!=null){
                int attendance=Math.min(100,c.monthWorkDays()*100/Math.max(1,(c.monthDays()*14+29)/30));
                int completion=t.progress()*100/t.required();
                evaluation=(completion*55+attendance*25+w.profile(id).administration()*20)/100;
                Role role=w.rules.get(pos.id()).role();
                if(role!=Role.STAFF){int weight=role==Role.CHIEF?25:15;evaluation=(evaluation*(100-weight)+Governance.performance(w,id)*weight)/100;}
                trust=(trust*3+evaluation)/4;poor=evaluation<40?poor+1:0;sum+=evaluation;reviews++;
                if(id==w.playerId())w.log(EventKind.PERSONNEL,id,"月度考核："+evaluation+"分，任务完成 "+completion+"%，出勤工作 "+c.monthWorkDays()+"日。");
            }
            archiveTask(w,pos.id(),false);
            w.cadres.put(id,new Cadre(id,c.grade(),c.serviceDays(),c.positionDays(),0,0,evaluation,trust,poor,sum,reviews));
            if(poor>=3){leave(w,id,Occupation.JOBSEEKER,"连续三次月度考核不合格，组织免职");}
            else startTask(w,w.positions.get(pos.id()));
        }
    }
    static void year(World w,int year){
        for(Cadre c:new ArrayList<>(w.cadres.values())){
            if(c.yearReviews()>0){
                int score=c.yearScoreSum()/c.yearReviews();String rating=score>=85?"优秀":score>=60?"合格":score>=40?"基本合格":"不合格";
                w.reviews.add(new AnnualReview(w.allocate(),c.personId(),year,score,c.yearReviews(),rating));
                if(c.personId()==w.playerId())w.log(EventKind.PERSONNEL,c.personId(),year+"年度考核："+rating+"（"+score+"分）。");
            }
            w.cadres.put(c.personId(),new Cadre(c.personId(),c.grade(),c.serviceDays(),c.positionDays(),c.monthDays(),c.monthWorkDays(),c.evaluation(),c.trust(),c.poorMonths(),0,0));
        }
        annualRecruitment(w);
    }
    /** Annual, capped county recruitment complement. Only real vacant posts are competed for. */
    static void annualRecruitment(World w){
        for(Organization org:w.organizations.values()){
            if(org.kind()!=OrgKind.GOVERNMENT||w.regions.get(org.regionId()).kind()!=RegionKind.COUNTY)continue;
            int supplements=0;boolean hasEntryVacancy=false;
            for(Rule rule:w.rules.values()){
                if(rule.requiredRank()!=Rank.CLERK)continue;
                Position pos=w.positions.get(rule.positionId());
                Organization employer=w.organizations.get(pos.organizationId());
                Region region=w.regions.get(employer.regionId());
                if(pos.organizationId()==org.id()&&pos.name().startsWith("基层补充专员"))supplements++;
                if(pos.occupantId()==0&&(region.id()==org.regionId()||region.parentId()==org.regionId()))hasEntryVacancy=true;
            }
            // At most three extra establishment slots per county; no displacement of incumbents.
            if(supplements>=3||hasEntryVacancy)continue;
            long id=w.allocate();
            w.positions.put(id,new Position(id,"基层补充专员"+(supplements+1),org.id(),0));
            w.rules.put(id,new Rule(id,Rank.CLERK,Role.STAFF,Education.VOCATIONAL));
            if(w.player().regionId()==org.regionId())w.log(EventKind.PERSONNEL,w.playerId(),"本县新增年度基层补充编制，按统一选拔规则公开报名。");
        }
        openVacancies(w);
    }
    static void endDay(World w){
        for(Person p:w.persons.values())if(currentPosition(w,p.id())!=0&&p.age(w.date())>=65)leave(w,p.id(),Occupation.RETIRED,"达到退休年龄，办理退休");
        List<Opening> due=new ArrayList<>();
        for(Opening o:w.openings.values())if(o.status()==OpeningStatus.OPEN&&!w.date().isBefore(o.deadline()))due.add(o);
        due.sort(Comparator.comparingInt((Opening o)->w.rules.get(o.positionId()).requiredRank().ordinal()).reversed().thenComparingLong(Opening::id));
        for(Opening o:due)resolve(w,o);
        openVacancies(w);
    }
    private static void resolve(World w,Opening o){
        Application application=pending(w);boolean applied=application!=null&&application.openingId()==o.id();
        List<Score> candidates=new ArrayList<>();String playerBlocked=applied?eligibility(w,w.playerId(),o):null;
        for(Person p:w.persons.values()){
            long id=p.id();
            if(id==w.playerId()&&!applied)continue;
            if(eligibility(w,id,o)!=null)continue;
            if(id!=w.playerId()){
                Rule current=w.rules.get(currentPosition(w,id));
                if(current!=null&&id!=o.recommendedId()&&w.rules.get(o.positionId()).requiredRank().ordinal()<=w.cadres.get(id).grade().ordinal())continue;
            }
            candidates.add(evaluate(w,id,o));
        }
        candidates.sort(Comparator.comparingInt(Score::total).reversed().thenComparingLong(Score::personId));
        Score best=candidates.isEmpty()?null:candidates.get(0);
        long winner=best==null||best.total()<48?0:best.personId();
        int winningScore=winner==0?-1:best.total();
        List<Score> top=new ArrayList<>(candidates.subList(0,Math.min(3,candidates.size())));
        w.openings.put(o.id(),new Opening(o.id(),o.positionId(),o.opened(),o.deadline(),winner==0?OpeningStatus.NO_CANDIDATE:OpeningStatus.SELECTED,o.recommendedId(),winner,candidates.size(),top));
        Politics.competition(w,candidates);
        if(winner!=0)appoint(w,winner,o.positionId());
        if(applied){
            Score playerScore=candidates.stream().filter(s->s.personId()==w.playerId()).findFirst().orElse(null);
            boolean won=winner==w.playerId();String reason=won?"组织选拔通过":playerBlocked!=null?playerBlocked:winner==0?"未达到选拔标准":"其他候选人综合评分更高";
            w.applications.put(application.id(),new Application(application.id(),o.id(),application.personId(),application.submitted(),w.date(),won?ApplicationStatus.SELECTED:ApplicationStatus.REJECTED,playerScore==null?-1:playerScore.total(),winningScore,reason));
            w.log(EventKind.PERSONNEL,application.personId(),"选拔结果："+reason+"（本人 "+(playerScore==null?"无有效评分":playerScore.total())+"，录用分 "+(winningScore<0?"无":winningScore)+"）。");
        }
    }
    private static void appoint(World w,long id,long post){
        Position target=w.positions.get(post);if(target.occupantId()!=0)throw new IllegalStateException("岗位已被占用");
        long old=currentPosition(w,id);Cadre c=w.cadres.get(id);
        if(old!=0){Position p=w.positions.get(old);archiveTask(w,old,true);w.positions.put(old,new Position(old,p.name(),p.organizationId(),0));}
        w.positions.put(post,new Position(post,target.name(),target.organizationId(),id));
        Rank grade=Rank.values()[Math.max(c.grade().ordinal(),w.rules.get(post).requiredRank().ordinal())];
        PersonLife.changeOccupation(w,id,Occupation.PUBLIC_POST,post);
        w.cadres.put(id,new Cadre(id,grade,c.serviceDays(),0,0,0,c.evaluation(),Math.max(55,c.trust()),0,c.yearScoreSum(),c.yearReviews()));
        startTask(w,w.positions.get(post));
        w.log(EventKind.PERSONNEL,id,w.persons.get(id).name()+"获任 "+w.organizations.get(target.organizationId()).name()+" · "+target.name()+"（"+grade.label+"）。");
    }
    private static void leave(World w,long id,Occupation next,String reason){
        long old=currentPosition(w,id);if(old==0)return;
        Position p=w.positions.get(old);archiveTask(w,old,true);w.positions.put(old,new Position(old,p.name(),p.organizationId(),0));
        Cadre c=w.cadres.get(id);PersonLife.changeOccupation(w,id,next,0);
        w.cadres.put(id,new Cadre(id,next==Occupation.RETIRED?c.grade():Rank.NONE,c.serviceDays(),0,0,0,c.evaluation(),c.trust(),0,c.yearScoreSum(),c.yearReviews()));
        w.log(EventKind.PERSONNEL,id,w.persons.get(id).name()+"："+reason+"；离开 "+p.name()+"。");
    }
    public static void resign(World w){
        if(currentPosition(w,w.playerId())==0)throw new IllegalArgumentException("当前无组织岗位");
        leave(w,w.playerId(),Occupation.JOBSEEKER,"本人辞去组织职务");w.governanceFocus=0;Politics.positionChanged(w);Integrity.positionChanged(w);openVacancies(w);w.validate();
    }
    static void disciplineLeave(World w,long person){
        if(w.rules.containsKey(currentPosition(w,person)))leave(w,person,Occupation.JOBSEEKER,"纪律处分免职");
        if(person==w.playerId())w.governanceFocus=0;
        openVacancies(w);
    }
    static long dailyBaseWage(World w,long id){
        Rule r=w.rules.get(currentPosition(w,id));if(r==null)return 34_000;
        return 26_000+3_500L*r.requiredRank().ordinal()+800L*w.cadres.get(id).grade().ordinal();
    }
    static void validate(World w,Set<Long> used){
        Set<Long> expected=new HashSet<>();
        for(Position pos:w.positions.values())if(w.organizations.get(pos.organizationId()).kind()==OrgKind.GOVERNMENT)expected.add(pos.id());
        if(!w.rules.keySet().equals(expected)||!w.cadres.keySet().equals(w.persons.keySet()))throw new IllegalStateException("人事资料缺失");
        for(Rule r:w.rules.values()){
            if(r.positionId()<=0||r.requiredRank()==null||r.requiredRank()==Rank.NONE||r.role()==null||r.minEducation()==null||!w.positions.containsKey(r.positionId()))throw new IllegalStateException("岗位规则无效");
        }
        for(var item:w.cadres.entrySet()){
            Cadre c=item.getValue();if(item.getKey()!=c.personId())throw new IllegalStateException("干部ID错误");
            Rule current=w.rules.get(currentPosition(w,c.personId()));
            if(c.grade()==null||c.serviceDays()<0||c.positionDays()<0||c.positionDays()>c.serviceDays()||c.monthDays()<0||c.monthDays()>31||c.monthWorkDays()<0||c.monthWorkDays()>c.monthDays()||c.evaluation()<0||c.evaluation()>100||c.trust()<0||c.trust()>100||c.poorMonths()<0||c.yearReviews()<0||c.yearReviews()>12||c.yearScoreSum()<0||c.yearScoreSum()>100*c.yearReviews()||
                current!=null&&c.grade().ordinal()<current.requiredRank().ordinal()||current==null&&w.profile(c.personId()).occupation()!=Occupation.RETIRED&&c.grade()!=Rank.NONE)
                throw new IllegalStateException("干部档案无效");
        }
        for(var item:w.tasks.entrySet()){
            Task t=item.getValue();Position p=w.positions.get(t.positionId());
            if(item.getKey()!=t.positionId()||p==null||p.occupantId()!=t.assignee()||t.status()!=TaskStatus.OPEN||!w.rules.containsKey(t.positionId()))throw new IllegalStateException("在办任务错误");
            validateTask(w,used,t);
        }
        for(Position p:w.positions.values())if(w.rules.containsKey(p.id())&&p.occupantId()!=0&&!w.tasks.containsKey(p.id()))throw new IllegalStateException("在职岗位无任务");
        for(Task t:w.taskHistory){if(t.status()==TaskStatus.OPEN)throw new IllegalStateException("历史任务仍在办");validateTask(w,used,t);}
        Set<Long> active=new HashSet<>();Set<Long> openingIds=w.openings.keySet();
        for(Opening o:w.openings.values()){
            if(o.id()<=0||!used.add(o.id())||!w.rules.containsKey(o.positionId())||o.opened().isAfter(w.date())||!o.deadline().isAfter(o.opened())||o.status()==null||o.candidateCount()<0||o.top().size()>3||o.top().size()>o.candidateCount()||o.recommendedId()!=0&&!w.persons.containsKey(o.recommendedId())||o.winnerId()!=0&&!w.persons.containsKey(o.winnerId())||
                o.status()==OpeningStatus.OPEN&&(!active.add(o.positionId())||w.positions.get(o.positionId()).occupantId()!=0||o.deadline().isBefore(w.date()))||
                (o.status()==OpeningStatus.SELECTED)!=(o.winnerId()!=0))throw new IllegalStateException("选拔记录无效");
            for(Score s:o.top())if(!w.persons.containsKey(s.personId())||s.politics()<-4||s.politics()>4)throw new IllegalStateException("候选人评分无效");
            if(o.winnerId()!=0&&(o.top().isEmpty()||o.top().get(0).personId()!=o.winnerId()))throw new IllegalStateException("录用结果与排名不一致");
        }
        int pending=0;
        for(Application a:w.applications.values()){
            if(a.id()<=0||!used.add(a.id())||!openingIds.contains(a.openingId())||a.personId()!=w.playerId()||a.submitted().isAfter(w.date())||a.status()==null||a.score()<-1||a.score()>110||a.winnerScore()<-1||a.winnerScore()>110)throw new IllegalStateException("报名记录无效");
            if(a.status()==ApplicationStatus.PENDING){pending++;if(a.decided()!=null||w.openings.get(a.openingId()).status()!=OpeningStatus.OPEN)throw new IllegalStateException("待决状态错误");}
            else if(a.decided()==null||a.decided().isBefore(a.submitted())||a.decided().isAfter(w.date()))throw new IllegalStateException("录用日期无效");
        }
        if(pending>1)throw new IllegalStateException("重复申请");
        Set<String> years=new HashSet<>();
        for(AnnualReview r:w.reviews)if(r.id()<=0||!used.add(r.id())||!w.persons.containsKey(r.personId())||r.year()>=w.date().getYear()||r.score()<0||r.score()>100||r.months()<1||r.months()>12||!years.add(r.personId()+":"+r.year()))throw new IllegalStateException("年度考核无效");
    }
    private static void validateTask(World w,Set<Long> used,Task t){
        if(t.id()<=0||!used.add(t.id())||!w.rules.containsKey(t.positionId())||!w.persons.containsKey(t.assignee())||t.opened().isAfter(w.date())||!t.due().isAfter(t.opened())||t.required()<1||t.progress()<0||t.progress()>t.required()||t.status()==null)throw new IllegalStateException("任务数据无效");
    }
}
