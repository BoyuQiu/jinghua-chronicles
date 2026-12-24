package game.jinghua.core;
import java.time.LocalDate;
import java.util.*;
import static game.jinghua.core.World.*;

/** V0.9 sandbox: fictional regions, population aggregates and exactly 100 NPCs. */
public final class Scenario {
    private Scenario() {}
    public static final LocalDate START = LocalDate.of(2025,1,1);
    public static World create(long seed, String name, String gender, int age) {
        return create(seed,name,gender,age,PersonLife.defaultSetup(age));
    }
    public static World create(long seed, String name, String gender, int age, PersonLife.Setup setup) {
        if(name==null || name.trim().isEmpty() || name.trim().length()>24 || gender==null || gender.trim().isEmpty() || gender.length()>16 || age<18 || age>65)
            throw new IllegalArgumentException("姓名1~24字，年龄18~65岁，性别不能为空");
        PersonLife.validateSetup(setup,age);
        World w=new World(seed, START);
        Random rng=new Random(seed);
        long nation=region(w,"津兰共和国",RegionKind.COUNTRY,0,2_400_000);
        long province=region(w,"东宁省",RegionKind.PROVINCE,nation,2_400_000);
        long central=org(w,"中央行政院",OrgKind.GOVERNMENT,nation,0);
        long provincial=org(w,"东宁省行政厅",OrgKind.GOVERNMENT,province,central);
        org(w,"津兰公民发展党",OrgKind.PARTY,nation,0);
        ArrayList<Long> counties=new ArrayList<>();
        String[] cityNames={"临江市","安州市"};
        String[][] countyNames={{"清河县","松原县","江源县"},{"永平县","丰宁县","石川县"}};
        for(int i=0;i<2;i++){
            long city=region(w,cityNames[i],RegionKind.CITY,province,1_200_000);
            long cityOffice=org(w,cityNames[i]+"行政署",OrgKind.GOVERNMENT,city,provincial);
            for(int j=0;j<3;j++){
                String n=countyNames[i][j];
                long county=region(w,n,RegionKind.COUNTY,city,400_000); counties.add(county);
                long office=org(w,n+"行政处",OrgKind.GOVERNMENT,county,cityOffice);
                org(w,n+"公共服务中心",OrgKind.INSTITUTION,county,0);
                org(w,n+"实业公司",OrgKind.ENTERPRISE,county,0);
                for(int k=0;k<2;k++){
                    String town=n.substring(0,n.length()-1)+(k==0?"东":"西")+"镇";
                    long t=region(w,town,RegionKind.TOWNSHIP,county,200_000);
                    org(w,town+"事务所",OrgKind.GOVERNMENT,t,office);
                }
            }
        }
        long home=counties.get(0);
        long family=household(w,name.trim()+"家庭",home);
        long player=person(w,name.trim(),gender.trim(),START.minusYears(age),home,family);
        w.setPlayer(player);
        asset(w,"个人存款",OwnerKind.PERSON,player,1_200_000);
        asset(w,"家庭储备金",OwnerKind.HOUSEHOLD,family,800_000);
        String[] surnames={"林","周","沈","许","陆","顾","韩","苏","程","梁","叶","陈","徐","何","杜","谢","唐","方","罗","蒋"};
        String[] given={"文远","知宁","明川","思源","清和","嘉言","静宜","明泽","若云","致远","安然","晓宁","嘉树","子衡","晨曦","文澜","康宁","晓辰","怀瑾","景行"};
        Set<String> names=new HashSet<>(); names.add(name.trim());
        ArrayList<Long> npcs=new ArrayList<>();
        ArrayList<Long> families=new ArrayList<>();
        for(int i=0;i<100;i++){
            long loc=counties.get((i/2)%counties.size());
            if(i%2==0) families.add(i==0 && setup.withParents()?family:household(w,"居民家庭"+(i/2+1),loc));
            String npc;
            do{npc=surnames[rng.nextInt(surnames.length)]+given[rng.nextInt(given.length)];}while(!names.add(npc));
            LocalDate birth=START.minusYears(23+rng.nextInt(41)).minusDays(rng.nextInt(365));
            boolean parent=setup.withParents() && i<2;
            if(parent) birth=START.minusYears(age+22+i*2);
            long id=person(w,npc,parent?(i==0?"男":"女"):(rng.nextBoolean()?"男":"女"),birth,loc,families.get(i/2)); npcs.add(id);
            if(parent){
                relation(w,player,id,i==0?"父亲":"母亲",70,80);
                relation(w,id,player,"子女",75,80);
            }
            asset(w,"个人存款",OwnerKind.PERSON,id,(5000+rng.nextInt(65001))*100L);
            if(i%2==1){
                relation(w,id,npcs.get(i-1),setup.withParents() && i==1?"配偶":"家庭成员",60,75);
                relation(w,npcs.get(i-1),id,setup.withParents() && i==1?"配偶":"家庭成员",60,75);
            }
        }
        for(int i=0;i<4;i++){long id=npcs.get(i+(setup.withParents()?2:0)); relation(w,player,id,"认识",15,40); relation(w,id,player,"认识",15,40);}
        Set<Long> occupied=new HashSet<>();
        for(Organization o:w.organizations.values()){
            long occupant=npcs.stream().filter(id->!occupied.contains(id) && w.persons.get(id).age(START)<65 && (o.regionId()==nation || o.regionId()==province || w.persons.get(id).regionId()==o.regionId() || w.regions.get(o.regionId()).parentId()==w.persons.get(id).regionId() || w.regions.get(w.persons.get(id).regionId()).parentId()==o.regionId())).findFirst().orElse(0L);
            if(occupant!=0) occupied.add(occupant);
            position(w,o.kind()==OrgKind.ENTERPRISE?"经理":"负责人",o.id(),occupant);
            position(w,"事务专员",o.id(),0);
        }
        PersonLife.initialize(w,setup);
        Finance.initialize(w);
        Bureaucracy.initialize(w);
        Economy.initialize(w);
        Governance.initialize(w);
        Politics.initialize(w);
        Integrity.initialize(w);
        FamilyLife.initialize(w);
        w.log(EventKind.WORLD_CREATED,0,"津兰测试世界建立。所有地区、机构、人物均属虚构。");
        w.validate();return w;
    }
    private static long region(World w,String n,RegionKind k,long p,long pop){long id=w.allocate();w.regions.put(id,new Region(id,n,k,p,pop));return id;}
    private static long org(World w,String n,OrgKind k,long r,long p){long id=w.allocate();w.organizations.put(id,new Organization(id,n,k,r,p));return id;}
    private static long household(World w,String n,long r){long id=w.allocate();w.households.put(id,new Household(id,n,r));return id;}
    private static long person(World w,String n,String g,LocalDate b,long r,long f){long id=w.allocate();w.persons.put(id,new Person(id,n,g,b,r,f));return id;}
    private static void asset(World w,String n,OwnerKind k,long o,long c){long id=w.allocate();w.assets.put(id,new Asset(id,n,k,o,c));}
    private static void relation(World w,long a,long b,String k,int af,int t){long id=w.allocate();w.relationships.put(id,new Relationship(id,a,b,k,af,t,w.date(),0));}
    private static void position(World w,String n,long o,long p){long id=w.allocate();w.positions.put(id,new Position(id,n,o,p));}
}
