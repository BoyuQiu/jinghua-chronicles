package game.jinghua.core;

import java.time.LocalDate;
import java.time.Period;
import java.util.*;
import java.util.function.Function;

/** All durable state. IDs are stable; no Android dependency. Money is integer cents. */
public final class World {
    public static final int SCHEMA = 11;
    public enum RegionKind { COUNTRY, PROVINCE, CITY, COUNTY, TOWNSHIP }
    public enum OrgKind { PARTY, GOVERNMENT, ENTERPRISE, INSTITUTION }
    public enum OwnerKind { PERSON, HOUSEHOLD, ORGANIZATION }
    public enum EventKind { WORLD_CREATED, BIRTHDAY, WEEK, MONTH, QUARTER, YEAR, PERSONAL_ACTION, MILESTONE, FINANCE, PERSONNEL, ECONOMY, GOVERNANCE, POLITICS, INTEGRITY, LIFE }
    public record Region(long id, String name, RegionKind kind, long parentId, long population) {}
    public record Organization(long id, String name, OrgKind kind, long regionId, long parentId) {}
    public record Position(long id, String name, long organizationId, long occupantId) {}
    public record Person(long id, String name, String gender, LocalDate birth, long regionId,
                         long householdId) {
        public int age(LocalDate date) { return Period.between(birth, date).getYears(); }
    }
    public record Household(long id, String name, long regionId) {}
    public record Asset(long id, String name, OwnerKind ownerKind, long ownerId, long cents) {}
    /** Directional; reverse relation must be explicitly represented when appropriate. */
    public record Relationship(long id, long fromId, long toId, String kind, int affinity, int trust, LocalDate lastContact, int interactions) {}
    public record Event(long id, LocalDate date, EventKind kind, long subjectId, String text) {}
    private final long seed;
    private LocalDate date;
    private long playerId;
    private long nextId = 1;
    final LinkedHashMap<Long,Region> regions = new LinkedHashMap<>();
    final LinkedHashMap<Long,Organization> organizations = new LinkedHashMap<>();
    final LinkedHashMap<Long,Position> positions = new LinkedHashMap<>();
    final LinkedHashMap<Long,Person> persons = new LinkedHashMap<>();
    final LinkedHashMap<Long,Household> households = new LinkedHashMap<>();
    final LinkedHashMap<Long,Asset> assets = new LinkedHashMap<>();
    final LinkedHashMap<Long,Relationship> relationships = new LinkedHashMap<>();
    final LinkedHashMap<Long,PersonLife.Profile> profiles = new LinkedHashMap<>();
    final LinkedHashMap<Long,Finance.Account> accounts = new LinkedHashMap<>();
    final ArrayList<Finance.Entry> journal = new ArrayList<>();
    final LinkedHashMap<Long,Bureaucracy.Rule> rules=new LinkedHashMap<>();
    final LinkedHashMap<Long,Bureaucracy.Cadre> cadres=new LinkedHashMap<>();
    final LinkedHashMap<Long,Bureaucracy.Task> tasks=new LinkedHashMap<>();
    final ArrayList<Bureaucracy.Task> taskHistory=new ArrayList<>();
    final LinkedHashMap<Long,Bureaucracy.Opening> openings=new LinkedHashMap<>();
    final LinkedHashMap<Long,Bureaucracy.Application> applications=new LinkedHashMap<>();
    final ArrayList<Bureaucracy.AnnualReview> reviews=new ArrayList<>();
    LocalDate economyStarted;
    final LinkedHashMap<Long,Economy.Leaf> economicLeaves=new LinkedHashMap<>();
    final LinkedHashMap<Long,Economy.Producer> producers=new LinkedHashMap<>();
    final LinkedHashMap<Long,Economy.Treasury> treasuries=new LinkedHashMap<>();
    final LinkedHashMap<Long,Economy.Snapshot> macroLatest=new LinkedHashMap<>();
    final ArrayList<Economy.Snapshot> macroHistory=new ArrayList<>();
    final ArrayList<Economy.FirmReport> firmHistory=new ArrayList<>();
    final ArrayList<Economy.FiscalReport> fiscalHistory=new ArrayList<>();
    LocalDate governanceStarted;
    long governanceFocus;
    final LinkedHashMap<Long,Governance.State> governance=new LinkedHashMap<>();
    final LinkedHashMap<Long,Governance.BudgetOrder> budgetOrders=new LinkedHashMap<>();
    final LinkedHashMap<Long,Governance.Project> projects=new LinkedHashMap<>();
    final ArrayList<Governance.Funding> projectFunding=new ArrayList<>();
    final ArrayList<Governance.Spend> governanceSpending=new ArrayList<>();
    final ArrayList<Governance.Review> governanceReviews=new ArrayList<>();
    LocalDate politicsStarted;
    final LinkedHashMap<Long,Politics.Profile> politics=new LinkedHashMap<>();
    final LinkedHashMap<Long,Politics.Committee> committees=new LinkedHashMap<>();
    final LinkedHashMap<Long,Politics.Application> politicalApplications=new LinkedHashMap<>();
    final LinkedHashMap<Long,Politics.Tie> politicalTies=new LinkedHashMap<>();
    final LinkedHashMap<Long,Politics.Meeting> politicalMeetings=new LinkedHashMap<>();
    LocalDate integrityStarted;
    final LinkedHashMap<Long,Integrity.Stake> stakes=new LinkedHashMap<>();
    final ArrayList<Integrity.Move> stakeMoves=new ArrayList<>();
    final LinkedHashMap<Long,Integrity.Duty> disclosureDuties=new LinkedHashMap<>();
    final LinkedHashMap<Long,Integrity.Declaration> declarations=new LinkedHashMap<>();
    final LinkedHashMap<Long,Integrity.Case> integrityCases=new LinkedHashMap<>();
    final LinkedHashMap<Long,Integrity.Referral> referrals=new LinkedHashMap<>();
    LocalDate familyStarted;
    final ArrayList<FamilyLife.Residence> residences=new ArrayList<>();
    final LinkedHashMap<Long,FamilyLife.Union> unions=new LinkedHashMap<>();
    final LinkedHashMap<Long,FamilyLife.Parentage> parentage=new LinkedHashMap<>();
    final LinkedHashMap<Long,FamilyLife.Pregnancy> pregnancies=new LinkedHashMap<>();
    final LinkedHashMap<Long,FamilyLife.ChildPlan> childPlans=new LinkedHashMap<>();
    final LinkedHashMap<Long,FamilyLife.Illness> illnesses=new LinkedHashMap<>();
    final ArrayList<FamilyLife.LifeCost> lifeCosts=new ArrayList<>();
    final LinkedHashMap<Long,FamilyLife.Job> jobs=new LinkedHashMap<>();
    PlayGuide.Settings guide=PlayGuide.defaults();
    final ArrayList<Event> events = new ArrayList<>();

    World(long seed, LocalDate date) { this.seed = seed; this.date = Objects.requireNonNull(date); }
    public long seed() { return seed; }
    public LocalDate date() { return date; }
    public long playerId() { return playerId; }
    public Person player() { return persons.get(playerId); }
    public long nextId() { return nextId; }
    long allocate() { return nextId++; }
    void restoreNextId(long value) { nextId = value; }
    void setPlayer(long id) { playerId = id; }
    void setDate(LocalDate date) { this.date = date; }
    void log(EventKind kind, long subject, String text) { events.add(new Event(allocate(), date, kind, subject, text)); }
    public Map<Long,Region> regions() { return Collections.unmodifiableMap(regions); }
    public Map<Long,Organization> organizations() { return Collections.unmodifiableMap(organizations); }
    public Map<Long,Position> positions() { return Collections.unmodifiableMap(positions); }
    public Map<Long,Person> persons() { return Collections.unmodifiableMap(persons); }
    public Map<Long,Household> households() { return Collections.unmodifiableMap(households); }
    public Map<Long,Asset> assets() { return Collections.unmodifiableMap(assets); }
    public Map<Long,Relationship> relationships() { return Collections.unmodifiableMap(relationships); }
    public Map<Long,PersonLife.Profile> profiles() { return Collections.unmodifiableMap(profiles); }
    public PersonLife.Profile profile(long id) { return profiles.get(id); }
    public Map<Long,Finance.Account> accounts() { return Collections.unmodifiableMap(accounts); }
    public List<Finance.Entry> journal() { return Collections.unmodifiableList(journal); }
    public Map<Long,Bureaucracy.Rule> rules(){return Collections.unmodifiableMap(rules);}
    public Map<Long,Bureaucracy.Cadre> cadres(){return Collections.unmodifiableMap(cadres);}
    public Map<Long,Bureaucracy.Task> tasks(){return Collections.unmodifiableMap(tasks);}
    public List<Bureaucracy.Task> taskHistory(){return Collections.unmodifiableList(taskHistory);}
    public Map<Long,Bureaucracy.Opening> openings(){return Collections.unmodifiableMap(openings);}
    public Map<Long,Bureaucracy.Application> applications(){return Collections.unmodifiableMap(applications);}
    public List<Bureaucracy.AnnualReview> reviews(){return Collections.unmodifiableList(reviews);}
    public LocalDate economyStarted(){return economyStarted;}
    public Map<Long,Economy.Leaf> economicLeaves(){return Collections.unmodifiableMap(economicLeaves);}
    public Map<Long,Economy.Producer> producers(){return Collections.unmodifiableMap(producers);}
    public Map<Long,Economy.Treasury> treasuries(){return Collections.unmodifiableMap(treasuries);}
    public Map<Long,Economy.Snapshot> macroLatest(){return Collections.unmodifiableMap(macroLatest);}
    public List<Economy.Snapshot> macroHistory(){return Collections.unmodifiableList(macroHistory);}
    public List<Economy.FirmReport> firmHistory(){return Collections.unmodifiableList(firmHistory);}
    public List<Economy.FiscalReport> fiscalHistory(){return Collections.unmodifiableList(fiscalHistory);}
    public LocalDate governanceStarted(){return governanceStarted;}
    public long governanceFocus(){return governanceFocus;}
    public Map<Long,Governance.State> governance(){return Collections.unmodifiableMap(governance);}
    public Map<Long,Governance.BudgetOrder> budgetOrders(){return Collections.unmodifiableMap(budgetOrders);}
    public Map<Long,Governance.Project> projects(){return Collections.unmodifiableMap(projects);}
    public List<Governance.Funding> projectFunding(){return Collections.unmodifiableList(projectFunding);}
    public List<Governance.Spend> governanceSpending(){return Collections.unmodifiableList(governanceSpending);}
    public List<Governance.Review> governanceReviews(){return Collections.unmodifiableList(governanceReviews);}
    public LocalDate politicsStarted(){return politicsStarted;}
    public Map<Long,Politics.Profile> politics(){return Collections.unmodifiableMap(politics);}
    public Map<Long,Politics.Committee> committees(){return Collections.unmodifiableMap(committees);}
    public Map<Long,Politics.Application> politicalApplications(){return Collections.unmodifiableMap(politicalApplications);}
    public Map<Long,Politics.Tie> politicalTies(){return Collections.unmodifiableMap(politicalTies);}
    public Map<Long,Politics.Meeting> politicalMeetings(){return Collections.unmodifiableMap(politicalMeetings);}
    public LocalDate integrityStarted(){return integrityStarted;}
    public Map<Long,Integrity.Stake> stakes(){return Collections.unmodifiableMap(stakes);}
    public List<Integrity.Move> stakeMoves(){return Collections.unmodifiableList(stakeMoves);}
    public Map<Long,Integrity.Duty> disclosureDuties(){return Collections.unmodifiableMap(disclosureDuties);}
    public Map<Long,Integrity.Declaration> declarations(){return Collections.unmodifiableMap(declarations);}
    public Map<Long,Integrity.Case> integrityCases(){return Collections.unmodifiableMap(integrityCases);}
    public Map<Long,Integrity.Referral> referrals(){return Collections.unmodifiableMap(referrals);}
    public LocalDate familyStarted(){return familyStarted;}
    public List<FamilyLife.Residence> residences(){return Collections.unmodifiableList(residences);}
    public Map<Long,FamilyLife.Union> unions(){return Collections.unmodifiableMap(unions);}
    public Map<Long,FamilyLife.Parentage> parentage(){return Collections.unmodifiableMap(parentage);}
    public Map<Long,FamilyLife.Pregnancy> pregnancies(){return Collections.unmodifiableMap(pregnancies);}
    public Map<Long,FamilyLife.ChildPlan> childPlans(){return Collections.unmodifiableMap(childPlans);}
    public Map<Long,FamilyLife.Illness> illnesses(){return Collections.unmodifiableMap(illnesses);}
    public List<FamilyLife.LifeCost> lifeCosts(){return Collections.unmodifiableList(lifeCosts);}
    public Map<Long,FamilyLife.Job> jobs(){return Collections.unmodifiableMap(jobs);}
    public List<Event> events() { return Collections.unmodifiableList(events); }

    public String regionPath(long id) {
        ArrayList<String> names = new ArrayList<>();
        for (Region r = regions.get(id); r != null; r = regions.get(r.parentId())) {
            names.add(r.name());
            if (names.size() > regions.size()) throw new IllegalStateException("地区循环");
        }
        Collections.reverse(names);
        return String.join(" / ", names);
    }
    public String positionName(long personId) {
        return positions.values().stream().filter(p -> p.occupantId() == personId)
            .map(p -> organizations.get(p.organizationId()).name() + " · " + p.name())
            .findFirst().orElse("暂无公共岗位");
    }
    public long personalAssets(long id) {
        return assets.values().stream().filter(a -> a.ownerKind() == OwnerKind.PERSON && a.ownerId() == id).mapToLong(Asset::cents).sum();
    }
    private static void require(boolean ok, String why) { if(!ok) throw new IllegalStateException(why); }
    private static <T> void ids(Set<Long> used, Map<Long,T> values, Function<T,Long> getId) {
        values.forEach((key,value) -> require(key > 0 && key.equals(getId.apply(value)) && used.add(key), "重复或错误ID：" + key));
    }
    public void validate() {
        Set<Long> used = new HashSet<>();
        ids(used,regions,Region::id); ids(used,organizations,Organization::id); ids(used,positions,Position::id);
        ids(used,persons,Person::id); ids(used,households,Household::id); ids(used,assets,Asset::id);
        ids(used,relationships,Relationship::id);
        require(persons.containsKey(playerId),"玩家不存在");
        long roots=0;
        for (Region r : regions.values()) {
            require(r.population() >= 0,"人口为负");
            if(r.kind()==RegionKind.COUNTRY) { roots++; require(r.parentId()==0,"国家上级错误"); }
            else { Region parent=regions.get(r.parentId()); require(parent!=null && parent.kind().ordinal()+1==r.kind().ordinal(),"行政层级错误"); }
        }
        require(roots==1,"国家根节点错误");
        for(Region r:regions.values()){
            long count=regions.values().stream().filter(c->c.parentId()==r.id()).count();
            if(count>0) require(regions.values().stream().filter(c->c.parentId()==r.id()).mapToLong(Region::population).sum()==r.population(),"地区人口不守恒");
        }
        for (Organization o:organizations.values()) {
            require(regions.containsKey(o.regionId()),"组织地区不存在");
            Set<Long> chain=new HashSet<>();
            Organization cursor=o;
            while(cursor!=null) {
                require(chain.add(cursor.id()),"组织循环");
                if(cursor.parentId()==0) break;
                cursor=organizations.get(cursor.parentId()); require(cursor!=null,"上级组织不存在");
            }
        }
        Set<Long> occupants=new HashSet<>();
        for(Position p:positions.values()) {
            require(organizations.containsKey(p.organizationId()),"岗位组织不存在");
            require(p.occupantId()==0 || (persons.containsKey(p.occupantId()) && occupants.add(p.occupantId())),"岗位任职者错误");
        }
        for(Household h:households.values()) require(regions.containsKey(h.regionId()),"家庭地区不存在");
        for(Person p:persons.values()) {
            require(regions.containsKey(p.regionId()) && households.containsKey(p.householdId()),"人物地区或家庭不存在");
            require(!p.birth().isAfter(date),"人物尚未出生");
        }
        for(Asset a:assets.values()) {
            require(a.cents()>=0,"资产金额为负");
            require(switch(a.ownerKind()){case PERSON -> persons.containsKey(a.ownerId());case HOUSEHOLD -> households.containsKey(a.ownerId());case ORGANIZATION -> organizations.containsKey(a.ownerId());},"资产所有人不存在");
        }
        for(Relationship r:relationships.values()) require(persons.containsKey(r.fromId()) && persons.containsKey(r.toId()) && r.fromId()!=r.toId() && r.affinity()>=-100 && r.affinity()<=100 && r.trust()>=0 && r.trust()<=100,"人物关系错误");
        Set<String> pairs=new HashSet<>();
        for(Relationship r:relationships.values()){
            require(pairs.add(r.fromId()+":"+r.toId()),"重复方向关系");
            require(r.lastContact()!=null && !r.lastContact().isAfter(date) && r.interactions()>=0,"关系统计无效");
        }
        require(profiles.keySet().equals(persons.keySet()),"人物档案缺失");
        for(var p:profiles.entrySet()) PersonLife.validate(this,p.getKey(),p.getValue());
        LocalDate prev=LocalDate.MIN;
        for(Event e:events) {
            require(e.id()>0 && used.add(e.id()) && !e.date().isBefore(prev) && !e.date().isAfter(date),"事件错误");
            require(e.subjectId()==0 || persons.containsKey(e.subjectId()),"事件主体错误"); prev=e.date();
        }
        Finance.validate(this,used);
        Bureaucracy.validate(this,used);
        Economy.validate(this,used);
        Governance.validate(this,used);
        Politics.validate(this,used);
        Integrity.validate(this,used);
        FamilyLife.validate(this,used);
        PlayGuide.validate(this);
        require(nextId>0 && used.stream().allMatch(v->v<nextId),"ID分配器错误");
    }
}
