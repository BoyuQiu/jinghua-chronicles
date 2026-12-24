package game.jinghua.core;

import java.time.LocalDate;
import java.util.*;
import static game.jinghua.core.World.*;

/** Fictional internal organization politics, separate from public office, personal friendship and money. */
public final class Politics {
    private Politics(){}
    public enum Standing {NONE("非成员"), MEMBER("普通成员"), COMMITTEE("委员"), SECRETARY("委员会负责人");
        public final String label;Standing(String s){label=s;}}
    public enum ApplicationStatus {PENDING("待审"), APPROVED("通过"), REJECTED("未通过"), WITHDRAWN("撤回");
        public final String label;ApplicationStatus(String s){label=s;}}
    public enum Agenda {
        LIVELIHOOD("民生与公共服务",Governance.Preset.LIVELIHOOD), INFRASTRUCTURE("基础设施",Governance.Preset.INFRASTRUCTURE),
        INDUSTRY("地方产业发展",Governance.Preset.INDUSTRIAL), FISCAL("财政稳健",Governance.Preset.AUSTERITY);
        public final String label;public final Governance.Preset preset;Agenda(String s,Governance.Preset p){label=s;preset=p;}
    }
    public enum Vote {SUPPORT("赞成"), OPPOSE("反对"), ABSTAIN("弃权");
        public final String label;Vote(String s){label=s;}}
    public enum MeetingStatus {OPEN("议事中"), PASSED("通过建议"), FAILED("未通过");
        public final String label;MeetingStatus(String s){label=s;}}
    public record Profile(long personId,LocalDate joined,int reputation,LocalDate lastContact){}
    public record Application(long id,long personId,long branch,LocalDate submitted,LocalDate due,LocalDate decided,ApplicationStatus status,String reason){}
    public record Committee(long regionId,LocalDate appointed,List<Long> members){
        public Committee{members=Collections.unmodifiableList(new ArrayList<>(members));}
        public long secretary(){return members.isEmpty()?0:members.get(0);}
    }
    public record Tie(long id,long from,long to,int trust,int cooperation,int rivalry,LocalDate last,int contacts){}
    public record Ballot(long personId,Vote vote,LocalDate date){}
    public record Meeting(long id,long regionId,long proposer,Agenda agenda,LocalDate opened,LocalDate deadline,LocalDate closed,
                          MeetingStatus status,List<Long> voters,List<Ballot> ballots){
        public Meeting{voters=Collections.unmodifiableList(new ArrayList<>(voters));ballots=Collections.unmodifiableList(new ArrayList<>(ballots));}
        public long count(Vote v){return ballots.stream().filter(b->b.vote()==v).count();}
        public boolean voted(long id){return ballots.stream().anyMatch(b->b.personId()==id);}
    }
    private static int clamp(int v){return Math.max(0,Math.min(100,v));}
    public static long party(World w){for(Organization o:w.organizations.values())if(o.kind()==OrgKind.PARTY)return o.id();return 0;}
    public static boolean member(World w,long id){Profile p=w.politics.get(id);return p!=null&&p.joined()!=null;}
    public static long branch(World w,long id){
        long region=Governance.jurisdiction(w,id);
        if(region!=0)return region;
        Person p=w.persons.get(id);if(p==null)return 0;
        long pos=Bureaucracy.currentPosition(w,id);
        return pos!=0&&w.organizations.get(w.positions.get(pos).organizationId()).kind()==OrgKind.PARTY?
            w.organizations.get(w.positions.get(pos).organizationId()).regionId():p.regionId();
    }
    public static Standing standing(World w,long id){
        if(!member(w,id))return Standing.NONE;
        Committee c=w.committees.get(branch(w,id));
        if(c!=null&&c.secretary()==id)return Standing.SECRETARY;
        return c!=null&&c.members().contains(id)?Standing.COMMITTEE:Standing.MEMBER;
    }
    public static List<Person> members(World w,long region){
        List<Person> list=new ArrayList<>();
        for(Person p:w.persons.values())if(member(w,p.id())&&branch(w,p.id())==region)list.add(p);
        return list;
    }
    static void initialize(World w){
        w.politicsStarted=w.date();
        for(Person p:w.persons.values()){
            long id=p.id();boolean official=Governance.jurisdiction(w,id)!=0||Bureaucracy.identity(w,id)==Bureaucracy.Identity.PARTY;
            boolean seeded=Bureaucracy.identity(w,id)==Bureaucracy.Identity.PARTY||id!=w.playerId()&&(official||new Random(w.seed()^id*0x9e3779b97f4a7c15L).nextInt(100)<36);
            w.politics.put(id,new Profile(id,seeded?w.date():null,50,null));
        }
        for(Region r:w.regions.values())w.committees.put(r.id(),new Committee(r.id(),w.date(),Collections.emptyList()));
        elect(w);
    }
    private static int merit(World w,long id){
        PersonLife.Profile p=w.profile(id);return (p.discipline()+p.communication()+w.politics.get(id).reputation()+w.cadres.get(id).evaluation())/4;
    }
    /** A separate appointment roster, never changes public positions, salary or government authority. */
    static void elect(World w){
        Map<Long,List<Long>> byRegion=new HashMap<>();
        for(Person p:w.persons.values())if(member(w,p.id())&&p.age(w.date())<65)byRegion.computeIfAbsent(branch(w,p.id()),x->new ArrayList<>()).add(p.id());
        for(Region r:w.regions.values()){
            List<Long> list=byRegion.getOrDefault(r.id(),new ArrayList<>());
            list.sort(Comparator.comparingInt((Long id)->merit(w,id)).reversed().thenComparingLong(Long::longValue));
            w.committees.put(r.id(),new Committee(r.id(),w.date(),list.subList(0,Math.min(3,list.size()))));
        }
    }
    static void positionChanged(World w){reconcile(w);}
    private static void reconcile(World w){
        for(Committee c:new ArrayList<>(w.committees.values())){
            List<Long> remain=new ArrayList<>();
            for(long id:c.members())if(member(w,id)&&branch(w,id)==c.regionId()&&w.persons.get(id).age(w.date())<65)remain.add(id);
            // A vacancy triggers appointment by the organization, not an individual command.
            if(!remain.equals(c.members())){
                List<Long> candidates=new ArrayList<>();
                for(Person p:members(w,c.regionId()))if(p.age(w.date())<65)candidates.add(p.id());
                candidates.sort(Comparator.comparingInt((Long id)->merit(w,id)).reversed().thenComparingLong(Long::longValue));
                w.committees.put(c.regionId(),new Committee(c.regionId(),w.date(),candidates.subList(0,Math.min(3,candidates.size()))));
            }
        }
    }
    public static Application pending(World w,long id){
        for(Application a:w.politicalApplications.values())if(a.personId()==id&&a.status()==ApplicationStatus.PENDING)return a;return null;
    }
    public static String applicationBlock(World w,long id){
        Person p=w.persons.get(id);if(p==null||p.age(w.date())<18||p.age(w.date())>=65)return "未达到入会年龄条件";
        if(member(w,id))return "已是组织成员";
        if(pending(w,id)!=null)return "已有待审申请";
        if(w.profile(id).knowledge()<40||w.profile(id).discipline()<40)return "知识和自律须达到40";
        for(Application a:w.politicalApplications.values())if(a.personId()==id&&a.decided()!=null&&a.decided().plusDays(30).isAfter(w.date()))return "上次申请处理后须等待30日";
        return null;
    }
    public static void apply(World w){submit(w,w.playerId());w.validate();}
    private static void submit(World w,long id){
        String reason=applicationBlock(w,id);if(reason!=null)throw new IllegalArgumentException(reason);
        long key=w.allocate();w.politicalApplications.put(key,new Application(key,id,branch(w,id),w.date(),w.date().plusDays(30),null,ApplicationStatus.PENDING,"等待组织审核"));
        if(id==w.playerId())w.log(EventKind.POLITICS,id,"提交津兰公民发展党成员申请。");
    }
    public static void withdraw(World w){
        Application a=pending(w,w.playerId());if(a==null)throw new IllegalArgumentException("暂无待审申请");
        w.politicalApplications.put(a.id(),new Application(a.id(),a.personId(),a.branch(),a.submitted(),a.due(),w.date(),ApplicationStatus.WITHDRAWN,"本人撤回"));w.validate();
    }
    public static void leave(World w){
        long id=w.playerId();Profile p=w.politics.get(id);if(p.joined()==null)throw new IllegalArgumentException("尚非组织成员");
        if(Bureaucracy.identity(w,id)==Bureaucracy.Identity.PARTY)throw new IllegalArgumentException("先辞去党务专职岗位");
        w.politics.put(id,new Profile(id,null,p.reputation(),p.lastContact()));reconcile(w);
        w.log(EventKind.POLITICS,id,"退出政治组织；行政职务及个人财务不变。");w.validate();
    }
    public static Tie tie(World w,long from,long to){
        for(Tie t:w.politicalTies.values())if(t.from()==from&&t.to()==to)return t;return new Tie(0,from,to,50,0,0,null,0);
    }
    public static boolean related(World w,long a,long b){
        if(a==b||!w.persons.containsKey(a)||!w.persons.containsKey(b))return false;
        long ar=Governance.jurisdiction(w,a),br=Governance.jurisdiction(w,b);
        if(ar!=0&&br!=0&&(ar==br||Bureaucracy.appointingAuthority(w,Bureaucracy.currentPosition(w,a))==b||Bureaucracy.appointingAuthority(w,Bureaucracy.currentPosition(w,b))==a))return true;
        return member(w,a)&&member(w,b)&&branch(w,a)==branch(w,b);
    }
    public static List<Person> contacts(World w,long id){
        List<Person> out=new ArrayList<>();for(Person p:w.persons.values())if(related(w,id,p.id()))out.add(p);return out;
    }
    public static String contactBlock(World w,long actor,long target){
        if(!related(w,actor,target))return "只能联系同组织成员、同级同事或直接上下级";
        Profile p=w.politics.get(actor);
        if(p.lastContact()!=null&&p.lastContact().plusDays(7).isAfter(w.date()))return "组织交流每7日最多一次";
        return PersonLife.blocked(w,actor,contactAction(w,actor),0);
    }
    public static PersonLife.Action contactAction(World w,long actor){
        return Governance.jurisdiction(w,actor)!=0?PersonLife.Action.WORK:PersonLife.Action.STUDY;
    }
    private static void shift(World w,long a,long b,int trust,int cooperation,int rivalry){
        Tie t=tie(w,a,b);
        long key=t.id()==0?w.allocate():t.id();
        w.politicalTies.put(key,new Tie(key,a,b,clamp(t.trust()+trust),clamp(t.cooperation()+cooperation),clamp(t.rivalry()+rivalry),w.date(),t.contacts()+1));
    }
    static void contact(World w,long target){
        long actor=w.playerId();String why=contactBlock(w,actor,target);if(why!=null)throw new IllegalArgumentException(why);
        Profile p=w.politics.get(actor);
        int gain=w.profile(actor).communication()>=60?3:2;
        shift(w,target,actor,gain,3,-1);shift(w,actor,target,2,3,-1);
        w.politics.put(actor,new Profile(actor,p.joined(),p.reputation(),w.date()));
        w.log(EventKind.POLITICS,actor,"与"+w.persons.get(target).name()+"进行组织工作交流，改善合作关系。");
    }
    /** Bounded, transparent influence for qualified incumbent candidates only. */
    static int appointmentModifier(World w,long person,long authority){
        if(Governance.jurisdiction(w,person)==0)return 0;
        int reputation=(w.politics.get(person).reputation()-50)/20;
        Tie t=tie(w,authority,person);
        return Math.max(-4,Math.min(4,reputation+(t.trust()-50)/20-t.rivalry()/40));
    }
    static void competition(World w,List<Bureaucracy.Score> candidates){
        if(candidates.size()<2)return;
        long a=candidates.get(0).personId(),b=candidates.get(1).personId();
        if(Governance.jurisdiction(w,a)==0||Governance.jurisdiction(w,b)==0)return;
        shift(w,a,b,-1,0,4);shift(w,b,a,-1,0,4);
    }
    public static Meeting openMeeting(World w,long region){
        for(Meeting m:w.politicalMeetings.values())if(m.regionId()==region&&m.status()==MeetingStatus.OPEN)return m;return null;
    }
    private static int quarter(LocalDate d){return d.getYear()*4+(d.getMonthValue()-1)/3;}
    public static String meetingBlock(World w,long actor,long region){
        Committee c=w.committees.get(region);
        if(c==null||!c.members().contains(actor))return "只有本支部现任委员会成员可发起议事";
        if(members(w,region).size()<2)return "支部至少需要两名成员";
        if(openMeeting(w,region)!=null)return "已有进行中的议事";
        for(Meeting m:w.politicalMeetings.values())if(m.regionId()==region&&quarter(m.opened())==quarter(w.date()))return "本季度已召开议事";
        return null;
    }
    public static void convene(World w,Agenda agenda){convene(w,w.playerId(),branch(w,w.playerId()),agenda);w.validate();}
    private static void convene(World w,long actor,long region,Agenda agenda){
        String reason=meetingBlock(w,actor,region);if(agenda==null||reason!=null)throw new IllegalArgumentException(reason==null?"议题无效":reason);
        List<Long> voters=new ArrayList<>();for(Person p:members(w,region))voters.add(p.id());
        long id=w.allocate();w.politicalMeetings.put(id,new Meeting(id,region,actor,agenda,w.date(),w.date().plusDays(7),null,MeetingStatus.OPEN,voters,Collections.emptyList()));
        if(voters.contains(w.playerId()))w.log(EventKind.POLITICS,w.playerId(),"支部召开议事："+agenda.label+"，7日内表决。");
    }
    public static String voteBlock(World w,long actor,Meeting m){
        if(m==null||m.status()!=MeetingStatus.OPEN||!w.date().isBefore(m.deadline()))return "议事已经结束";
        if(!m.voters().contains(actor)||!member(w,actor)||branch(w,actor)!=m.regionId())return "无本次议事表决资格";
        if(m.voted(actor))return "已经表决";
        return null;
    }
    public static void vote(World w,long meeting,Vote vote){
        Meeting m=w.politicalMeetings.get(meeting);String reason=voteBlock(w,w.playerId(),m);
        if(vote==null||reason!=null)throw new IllegalArgumentException(reason==null?"表决无效":reason);
        cast(w,m,w.playerId(),vote);w.validate();
    }
    private static void cast(World w,Meeting m,long id,Vote vote){
        List<Ballot> b=new ArrayList<>(m.ballots());b.add(new Ballot(id,vote,w.date()));
        w.politicalMeetings.put(m.id(),new Meeting(m.id(),m.regionId(),m.proposer(),m.agenda(),m.opened(),m.deadline(),null,m.status(),m.voters(),b));
    }
    private static Agenda priority(World w,long region){
        Governance.State s=w.governance.get(region);
        Economy.FiscalReport f=Economy.lastFiscal(w,region);
        if(f!=null&&f.borrowing()>0)return Agenda.FISCAL;
        if(s.infrastructure()<Math.min(s.business(),(s.education()+s.health()+s.welfare())/3))return Agenda.INFRASTRUCTURE;
        if(s.business()<(s.education()+s.health()+s.welfare())/3)return Agenda.INDUSTRY;
        return Agenda.LIVELIHOOD;
    }
    public static Agenda advisory(World w,long region){
        Meeting latest=null;for(Meeting m:w.politicalMeetings.values())if(m.regionId()==region&&m.status()==MeetingStatus.PASSED&&!m.closed().plusDays(100).isBefore(w.date())&&(latest==null||m.id()>latest.id()))latest=m;
        return latest==null?null:latest.agenda();
    }
    static void month(World w){
        for(Profile p:new ArrayList<>(w.politics.values())){
            int target=Governance.jurisdiction(w,p.personId())==0?50:w.cadres.get(p.personId()).evaluation();
            int rep=clamp((p.reputation()*4+target)/5);
            w.politics.put(p.personId(),new Profile(p.personId(),p.joined(),rep,p.lastContact()));
        }
        // Professional assessments form independent directional ties; no automatic friendship or financial benefit.
        for(Person p:w.persons.values()){
            long id=p.id(),position=Bureaucracy.currentPosition(w,id);
            if(Governance.jurisdiction(w,id)==0)continue;
            long boss=Bureaucracy.appointingAuthority(w,position);
            if(boss!=0&&boss!=id){
                int eval=w.cadres.get(id).evaluation();
                shift(w,boss,id,eval>=65?2:eval<45?-2:0,eval>=65?2:0,0);
            }
        }
    }
    static void endDay(World w){
        reconcile(w);
        for(Application a:new ArrayList<>(w.politicalApplications.values()))if(a.status()==ApplicationStatus.PENDING&&!w.date().isBefore(a.due())){
            Person p=w.persons.get(a.personId());boolean ok=p.age(w.date())<65&&w.profile(p.id()).knowledge()>=40&&w.profile(p.id()).discipline()>=40;
            if(ok){Profile old=w.politics.get(p.id());w.politics.put(p.id(),new Profile(p.id(),w.date(),old.reputation(),old.lastContact()));}
            w.politicalApplications.put(a.id(),new Application(a.id(),p.id(),a.branch(),a.submitted(),a.due(),w.date(),ok?ApplicationStatus.APPROVED:ApplicationStatus.REJECTED,ok?"符合成员审核条件":"未满足审核条件"));
            if(p.id()==w.playerId())w.log(EventKind.POLITICS,p.id(),ok?"组织成员申请通过。":"组织成员申请未通过。");
        }
        for(Meeting original:new ArrayList<>(w.politicalMeetings.values()))if(original.status()==MeetingStatus.OPEN){
            Meeting m=w.politicalMeetings.get(original.id());
            if(w.date().isBefore(m.deadline())){
                if(w.date().isBefore(m.opened().plusDays(3)))continue;
                for(long id:m.voters())if(id!=w.playerId()&&voteBlock(w,id,m)==null){
                    Vote vote=m.agenda()==priority(w,m.regionId())?Vote.SUPPORT:
                        new Random(w.seed()^m.id()*31^id).nextInt(100)<35?Vote.SUPPORT:Vote.OPPOSE;
                    cast(w,m,id,vote);m=w.politicalMeetings.get(m.id());
                }
            }else{
                boolean pass=m.count(Vote.SUPPORT)*2>m.voters().size();
                w.politicalMeetings.put(m.id(),new Meeting(m.id(),m.regionId(),m.proposer(),m.agenda(),m.opened(),m.deadline(),w.date(),pass?MeetingStatus.PASSED:MeetingStatus.FAILED,m.voters(),m.ballots()));
                for(Ballot a:m.ballots())for(Ballot b:m.ballots())if(a.personId()!=b.personId()&&a.vote()!=Vote.ABSTAIN&&b.vote()!=Vote.ABSTAIN){
                    boolean same=a.vote()==b.vote();
                    shift(w,a.personId(),b.personId(),0,same?1:0,same?0:1);
                }
                if(m.voters().contains(w.playerId()))w.log(EventKind.POLITICS,w.playerId(),m.agenda().label+(pass?"：组织建议通过。":"：未获过半赞成。"));
            }
        }
        if(w.date().getDayOfMonth()==1&&(w.date().getMonthValue()-1)%3==0){
            elect(w);
            for(Committee c:w.committees.values())if(c.secretary()!=0&&c.secretary()!=w.playerId()&&meetingBlock(w,c.secretary(),c.regionId())==null)
                convene(w,c.secretary(),c.regionId(),priority(w,c.regionId()));
            for(Person p:w.persons.values())if(p.id()!=w.playerId()&&Governance.jurisdiction(w,p.id())!=0&&applicationBlock(w,p.id())==null)submit(w,p.id());
        }
    }
    static void validate(World w,Set<Long> used){
        if(w.politicsStarted==null||w.politicsStarted.isAfter(w.date())||party(w)==0||!w.politics.keySet().equals(w.persons.keySet())||!w.committees.keySet().equals(w.regions.keySet()))throw new IllegalStateException("政治组织数据缺失");
        for(var e:w.politics.entrySet()){
            Profile p=e.getValue();if(e.getKey()!=p.personId()||p.reputation()!=clamp(p.reputation())||!validDate(w,p.joined())||!validDate(w,p.lastContact()))throw new IllegalStateException("政治档案错误");
        }
        Set<Long> seats=new HashSet<>();
        for(var e:w.committees.entrySet()){
            Committee c=e.getValue();if(e.getKey()!=c.regionId()||c.appointed()==null||!validDate(w,c.appointed())||c.members().size()>3)throw new IllegalStateException("委员会错误");
            for(long id:c.members())if(!seats.add(id)||!member(w,id)||branch(w,id)!=c.regionId()||w.persons.get(id).age(w.date())>=65)throw new IllegalStateException("委员会任职资格错误");
        }
        Set<Long> pending=new HashSet<>();
        for(var e:w.politicalApplications.entrySet()){
            Application a=e.getValue();if(a.id()<=0||e.getKey()!=a.id()||!used.add(a.id())||!w.persons.containsKey(a.personId())||!w.regions.containsKey(a.branch())||a.status()==null||a.submitted()==null||!validDate(w,a.submitted())||!a.submitted().plusDays(30).equals(a.due())||!validDate(w,a.decided())||
                a.status()==ApplicationStatus.PENDING&&(a.decided()!=null||member(w,a.personId())||!pending.add(a.personId())||!w.date().isBefore(a.due()))||
                a.status()!=ApplicationStatus.PENDING&&(a.decided()==null||a.decided().isBefore(a.submitted()))||
                (a.status()==ApplicationStatus.APPROVED||a.status()==ApplicationStatus.REJECTED)&&a.decided().isBefore(a.due()))throw new IllegalStateException("组织申请错误");
        }
        Set<String> pairs=new HashSet<>();
        for(var e:w.politicalTies.entrySet()){
            Tie t=e.getValue();if(t.id()<=0||e.getKey()!=t.id()||!used.add(t.id())||t.from()==t.to()||!w.persons.containsKey(t.from())||!w.persons.containsKey(t.to())||!pairs.add(t.from()+":"+t.to())||t.last()==null||!validDate(w,t.last())||t.contacts()<1||t.trust()!=clamp(t.trust())||t.cooperation()!=clamp(t.cooperation())||t.rivalry()!=clamp(t.rivalry()))throw new IllegalStateException("政治关系错误");
        }
        Set<String> quarters=new HashSet<>();Set<Long> open=new HashSet<>();
        for(var e:w.politicalMeetings.entrySet()){
            Meeting m=e.getValue();if(m.id()<=0||e.getKey()!=m.id()||!used.add(m.id())||!w.regions.containsKey(m.regionId())||!w.persons.containsKey(m.proposer())||m.agenda()==null||m.status()==null||m.opened()==null||!validDate(w,m.opened())||!m.opened().plusDays(7).equals(m.deadline())||!quarters.add(m.regionId()+":"+quarter(m.opened()))||m.voters().size()<2||!m.voters().contains(m.proposer())||!validDate(w,m.closed()))throw new IllegalStateException("议事记录错误");
            Set<Long> voters=new HashSet<>(),voted=new HashSet<>();
            for(long id:m.voters())if(!w.persons.containsKey(id)||!voters.add(id))throw new IllegalStateException("议事名册错误");
            for(Ballot b:m.ballots())if(!voters.contains(b.personId())||!voted.add(b.personId())||b.vote()==null||b.date()==null||b.date().isBefore(m.opened())||!b.date().isBefore(m.deadline())||!validDate(w,b.date()))throw new IllegalStateException("表决错误");
            if(m.status()==MeetingStatus.OPEN){if(m.closed()!=null||!open.add(m.regionId())||!w.date().isBefore(m.deadline()))throw new IllegalStateException("未关闭议事错误");}
            else if(m.closed()==null||m.closed().isBefore(m.deadline())||(m.status()==MeetingStatus.PASSED)!=(m.count(Vote.SUPPORT)*2>m.voters().size()))throw new IllegalStateException("议事结果错误");
        }
    }
    private static boolean validDate(World w,LocalDate d){return d==null||!d.isBefore(w.politicsStarted)&&!d.isAfter(w.date());}
}
