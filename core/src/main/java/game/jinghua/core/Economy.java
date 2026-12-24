package game.jinghua.core;

import java.time.LocalDate;
import java.util.*;
import static game.jinghua.core.World.*;

/** Fictional regional economy. All money is integer cents; indices use 10,000 = 100. */
public final class Economy {
    private Economy(){}
    public enum Sector {
        AGRICULTURE("农业",650_000,320_000,6_000_000,65),
        INDUSTRY("工业",1_100_000,520_000,12_000_000,45),
        SERVICES("服务业",900_000,430_000,8_000_000,70);
        public final String label;final long valuePerWorker,wagePerWorker,capitalPerWorker;final int valueShare;
        Sector(String s,long value,long wage,long capital,int share){label=s;valuePerWorker=value;wagePerWorker=wage;capitalPerWorker=capital;valueShare=share;}
    }
    public enum Ownership { PUBLIC("国有"), PRIVATE("民营");
        public final String label;Ownership(String s){label=s;}
    }
    public record Leaf(long regionId,long laborForce,int price,int wage,int demand){}
    /** Named organizations and disjoint residual industry groups. No producer is counted twice. */
    public record Producer(long id,long organizationId,long regionId,String name,Sector sector,Ownership ownership,
                           long normalWorkers,long workers,int productivity,long capital,long cash,long debt){}
    public record FirmReport(long producerId,LocalDate month,int days,long workers,
                             long realValue,long valueAdded,long sales,long inputs,long wages,long businessTax,long payrollTax,
                             long interest,long depreciation,long profit,long dividends,long investment,long borrowing,long repayment,
                             long openingCapital,long openingCash,long openingDebt,long closingCapital,long closingCash,long closingDebt){}
    public record Treasury(long regionId,long cash,long debt){}
    public record FiscalReport(long regionId,LocalDate month,int days,long openingCash,long openingDebt,long tax,long dividends,
                               long transferIn,long transferOut,long operations,long investment,long interest,long borrowing,long repayment,
                               long closingCash,long closingDebt){
        public long revenue(){return tax+dividends+transferIn;}
        public long expenditure(){return transferOut+operations+investment+interest;}
        public long balance(){return revenue()-expenditure();}
    }
    public record FiscalSummary(long tax,long dividends,long netTransfers,long operations,long investment,long interest,
                                long borrowing,long repayment,long closingCash,long closingDebt){
        public long balance(){return tax+dividends+netTransfers-operations-investment-interest;}
    }
    public record Snapshot(long regionId,LocalDate month,int days,long population,long laborForce,long employed,
                           long realGdp,long nominalGdp,long agriculture,long industry,long services,long publicGdp,
                           long consumption,long tax,long dividends,int price,int wage,int demand){
        public double unemployment(){return laborForce==0?0:100.0*(laborForce-employed)/laborForce;}
        public long annualizedGdp(){return days==0?nominalGdp*12:nominalGdp*month.lengthOfMonth()/days*12;}
    }
    private static int clamp(int n,int min,int max){return Math.max(min,Math.min(max,n));}
    private static long scale(long n,long numerator,long denominator){
        if(n<0||numerator<0||denominator<=0)throw new IllegalArgumentException("缩放参数非法");
        return Math.addExact(Math.multiplyExact(n/denominator,numerator),Math.multiplyExact(n%denominator,numerator)/denominator);
    }
    private static long apportion(long n,int days,int total){return scale(n,days,total);}
    private static Random random(World w,long salt){return new Random(w.seed()^salt*0x9e3779b97f4a7c15L^w.date().toEpochDay()*0xd1b54a32d192ed03L);}
    private static boolean within(World w,long leaf,long ancestor){
        for(Region r=w.regions.get(leaf);r!=null;r=w.regions.get(r.parentId()))if(r.id()==ancestor)return true;return false;
    }
    public static long countryId(World w){return w.regions.values().stream().filter(r->r.kind()==RegionKind.COUNTRY).findFirst().get().id();}
    public static Snapshot report(World w,long region){return w.macroLatest.get(region);}
    public static int priceIndex(World w,long region){Snapshot s=report(w,region);return s==null?10000:s.price();}
    public static int wageIndex(World w,long region){Snapshot s=report(w,region);return s==null?10000:s.wage();}
    public static long indexedCost(World w,long region,long base){return scale(base,priceIndex(w,region),10000);}
    public static long indexedWage(World w,long region,long base){return scale(base,wageIndex(w,region),10000);}
    public static List<Snapshot> history(World w,long region,int limit){
        if(limit<1||limit>500)throw new IllegalArgumentException("历史范围无效");
        List<Snapshot> result=new ArrayList<>();
        for(int i=w.macroHistory.size()-1;i>=0&&result.size()<limit;i--){Snapshot s=w.macroHistory.get(i);if(s.regionId()==region)result.add(s);}
        Collections.reverse(result);return result;
    }
    public static Double growth(World w,long region,boolean annual){
        Snapshot current=report(w,region);if(current==null||current.days()!=current.month().lengthOfMonth())return null;
        LocalDate previous=current.month().minusMonths(annual?12:1);
        for(int i=w.macroHistory.size()-1;i>=0;i--){
            Snapshot p=w.macroHistory.get(i);
            if(p.regionId()==region&&p.month().equals(previous)&&p.days()==p.month().lengthOfMonth()&&p.realGdp()>0)
                return 100.0*(current.realGdp()/(double)p.realGdp()-1);
        }
        return null;
    }
    public static Double inflation(World w,long region){
        Snapshot s=report(w,region);if(s==null||s.days()==0)return null;
        LocalDate prev=s.month().minusMonths(1);int base=10000;
        for(int i=w.macroHistory.size()-1;i>=0;i--){Snapshot p=w.macroHistory.get(i);if(p.regionId()==region&&p.month().equals(prev)){base=p.price();break;}}
        return 100.0*(s.price()/(double)base-1);
    }
    public static FirmReport lastFirm(World w,long producer){
        for(int i=w.firmHistory.size()-1;i>=0;i--)if(w.firmHistory.get(i).producerId()==producer)return w.firmHistory.get(i);return null;
    }
    public static FiscalReport lastFiscal(World w,long region){
        for(int i=w.fiscalHistory.size()-1;i>=0;i--)if(w.fiscalHistory.get(i).regionId()==region)return w.fiscalHistory.get(i);return null;
    }
    public static List<Producer> producers(World w,long region){
        List<Producer> result=new ArrayList<>();for(Producer p:w.producers.values())if(within(w,p.regionId(),region))result.add(p);return result;
    }
    public static long consolidatedDebt(World w,long region){
        long total=0;for(Treasury t:w.treasuries.values())if(within(w,t.regionId(),region))total=Math.addExact(total,t.debt());return total;
    }
    public static long consolidatedCash(World w,long region){
        long total=0;for(Treasury t:w.treasuries.values())if(within(w,t.regionId(),region))total=Math.addExact(total,t.cash());return total;
    }
    public static FiscalSummary consolidatedFiscal(World w,long region){
        long tax=0,div=0,trans=0,ops=0,inv=0,interest=0,borrow=0,repay=0;
        Snapshot snapshot=report(w,region);if(snapshot==null||snapshot.days()==0)return null;
        for(Treasury t:w.treasuries.values())if(within(w,t.regionId(),region)){
            FiscalReport f=lastFiscal(w,t.regionId());
            if(f!=null){tax+=f.tax();div+=f.dividends();trans+=f.transferIn()-f.transferOut();ops+=f.operations();inv+=f.investment();interest+=f.interest();borrow+=f.borrowing();repay+=f.repayment();}
        }
        return new FiscalSummary(tax,div,trans,ops,inv,interest,borrow,repay,consolidatedCash(w,region),consolidatedDebt(w,region));
    }
    /** Tax on fictional sample wages. Aggregate payroll withholding approximates the entire population independently. */
    public static long personalTax(long income){
        long taxable=Math.max(0,income-400_000);
        return scale(Math.min(taxable,300_000),5,100)+scale(Math.max(0,taxable-300_000),12,100);
    }
    static int fundReturn(World w,int base){
        Snapshot n=report(w,countryId(w));if(n==null||n.days()==0)return base;
        return clamp(base+(n.demand()-10000)/18,-300,300);
    }
    static void initialize(World w){
        w.economyStarted=w.date();
        Map<Long,Long> namedLocation=new LinkedHashMap<>();
        for(Organization o:w.organizations.values())if(o.kind()==OrgKind.ENTERPRISE){
            long leaf=w.regions.values().stream().filter(r->r.kind()==RegionKind.TOWNSHIP&&r.parentId()==o.regionId()).findFirst().get().id();
            namedLocation.put(o.id(),leaf);
        }
        for(Region r:w.regions.values()){
            long pop=r.population();long cash=pop*15_000L,debt=pop*120_000L;
            w.treasuries.put(r.id(),new Treasury(r.id(),cash,debt));
            if(r.kind()!=RegionKind.TOWNSHIP)continue;
            Random rng=random(w,r.id());long labor=scale(pop,53+rng.nextInt(5),100);
            long employed=scale(labor,90+rng.nextInt(5),100);
            w.economicLeaves.put(r.id(),new Leaf(r.id(),labor,10000,10000,10000));
            int agriculture=18+rng.nextInt(10),industry=33+rng.nextInt(10);
            long[] sectorWorkers={scale(employed,agriculture,100),scale(employed,industry,100),0};sectorWorkers[2]=employed-sectorWorkers[0]-sectorWorkers[1];
            for(Sector sector:Sector.values()){
                long jobs=sectorWorkers[sector.ordinal()];int publicShare=sector==Sector.INDUSTRY?40:sector==Sector.AGRICULTURE?20:30;
                long publicJobs=scale(jobs,publicShare,100),privateJobs=jobs-publicJobs;
                if(sector==Sector.INDUSTRY){
                    for(var entry:namedLocation.entrySet())if(entry.getValue()==r.id()){
                        long named=Math.max(1,publicJobs/3);publicJobs-=named;
                        makeProducer(w,entry.getKey(),r.id(),w.organizations.get(entry.getKey()).name(),sector,Ownership.PUBLIC,named);
                    }
                }
                makeProducer(w,0,r.id(),r.name()+sector.label+"国有企业集合",sector,Ownership.PUBLIC,publicJobs);
                makeProducer(w,0,r.id(),r.name()+sector.label+"民营企业集合",sector,Ownership.PRIVATE,privateJobs);
            }
        }
        Map<Long,Snapshot> leaves=new LinkedHashMap<>();
        for(Leaf l:w.economicLeaves.values())leaves.put(l.regionId(),baseline(w,l));
        rollup(w,leaves,false);
    }
    private static void makeProducer(World w,long org,long region,String name,Sector sector,Ownership ownership,long jobs){
        long id=w.allocate();long capital=jobs*sector.capitalPerWorker*12/10;
        long cash=jobs*sector.wagePerWorker*2,debt=capital/3;
        w.producers.put(id,new Producer(id,org,region,name,sector,ownership,jobs,jobs,10000,capital,cash,debt));
    }
    private static Snapshot baseline(World w,Leaf l){
        long[] sectors=new long[3];long output=0,pub=0,employed=0,consumption=0;
        for(Producer p:w.producers.values())if(p.regionId()==l.regionId()){
            long va=p.workers()*p.sector().valuePerWorker;sectors[p.sector().ordinal()]+=va;output+=va;
            if(p.ownership()==Ownership.PUBLIC)pub+=va;employed+=p.workers();
            consumption+=p.workers()*p.sector().wagePerWorker*72/100;
        }
        return new Snapshot(l.regionId(),w.date().withDayOfMonth(1),0,w.regions.get(l.regionId()).population(),l.laborForce(),employed,output,output,sectors[0],sectors[1],sectors[2],pub,consumption,0,0,10000,10000,10000);
    }
    private static void rollup(World w,Map<Long,Snapshot> leaves,boolean history){
        for(Region r:w.regions.values()){
            long labor=0,jobs=0,real=0,nominal=0,ag=0,ind=0,svc=0,pub=0,cons=0,tax=0,div=0,pop=0,price=0,wage=0,demand=0;
            LocalDate month=null;int days=0;
            for(Snapshot s:leaves.values())if(within(w,s.regionId(),r.id())){
                month=s.month();days=s.days();pop+=s.population();labor+=s.laborForce();jobs+=s.employed();real+=s.realGdp();nominal+=s.nominalGdp();
                ag+=s.agriculture();ind+=s.industry();svc+=s.services();pub+=s.publicGdp();cons+=s.consumption();tax+=s.tax();div+=s.dividends();
                price+=s.population()*s.price();wage+=s.population()*s.wage();demand+=s.population()*s.demand();
            }
            Snapshot s=new Snapshot(r.id(),month,days,pop,labor,jobs,real,nominal,ag,ind,svc,pub,cons,tax,div,(int)(price/pop),(int)(wage/pop),(int)(demand/pop));
            w.macroLatest.put(r.id(),s);if(history)w.macroHistory.add(s);
        }
    }
    static void month(World w){
        LocalDate month=w.date().minusMonths(1).withDayOfMonth(1);
        LocalDate from=w.economyStarted.isAfter(month)?w.economyStarted:month;
        int days=(int)(w.date().toEpochDay()-from.toEpochDay()),total=month.lengthOfMonth();
        if(days<=0)return;
        if(days>total)throw new IllegalStateException("经济结算周期异常");
        Map<Long,Long> taxes=new LinkedHashMap<>(),dividends=new LinkedHashMap<>();
        Map<Long,Snapshot> leafReports=new LinkedHashMap<>();
        long elapsed=(month.getYear()-w.economyStarted.getYear())*12L+month.getMonthValue()-w.economyStarted.getMonthValue();
        int phase=(int)Math.floorMod(w.seed(),60L);
        int cycle=random(w,911).nextInt(241)-120+(int)(StrictMath.sin((elapsed+phase)*2*StrictMath.PI/60.0)*100);
        for(Leaf old:new ArrayList<>(w.economicLeaves.values())){
            long leafId=old.regionId();Region town=w.regions.get(leafId);
            Snapshot prior=report(w,leafId);
            int strain=sampleStrain(w,town.parentId());
            int jobGap=prior==null?8:(int)Math.round(prior.unemployment());
            int realWage=clamp((int)scale(old.wage(),10000,old.price()),7000,14000);
            int wageDemand=clamp((realWage-10000)/90,-35,35);
            int fiscalPulse=publicDemand(w,town);
            int demandDelta=(10000-old.demand())/9+cycle+random(w,leafId).nextInt(121)-60+15-strain/5
                +(8-jobGap)*3+wageDemand+fiscalPulse+Governance.demandEffect(w,leafId);
            int demand=clamp(old.demand()+demandDelta*days/total,7500,13000);
            // Price responds to demand relative to supply; wage follows price and labor tightness gradually.
            int inflation=clamp(15+(demand-10000)/35+(7-jobGap)*3+random(w,leafId+31).nextInt(41)-20,-100,150);
            int price=clamp((int)scale(old.price(),10000+inflation*days/total,10000),6000,30000);
            int wageChange=clamp(10+inflation/2+(7-jobGap)*4,-80,140);
            int wage=clamp((int)scale(old.wage(),10000+wageChange*days/total,10000),6000,30000);
            Leaf current=new Leaf(leafId,old.laborForce(),price,wage,demand);w.economicLeaves.put(leafId,current);
            List<Producer> cells=new ArrayList<>();for(Producer p:w.producers.values())if(p.regionId()==leafId)cells.add(p);
            long[] wanted=new long[cells.size()];long sum=0;
            for(int i=0;i<cells.size();i++){
                Producer p=cells.get(i);
                FirmReport previous=lastFirm(w,p.id());
                int profitability=0;
                if(previous!=null&&previous.valueAdded()>0){
                    long margin=previous.profit()*100/previous.valueAdded();
                    profitability=clamp((int)(margin-12)*12,-1800,350);
                }
                if(p.capital()>0&&p.debt()>p.capital())profitability-=300;
                if(p.ownership()==Ownership.PUBLIC)profitability/=2;
                long target=scale(p.normalWorkers(),clamp(demand+profitability+Governance.businessEffect(w,leafId),3000,14000),10000);
                long capacity=p.capital()/p.sector().capitalPerWorker;
                long adjusted=p.workers()+(target-p.workers())*days/((p.ownership()==Ownership.PUBLIC?4L:3L)*total);
                if(adjusted==p.workers()&&target!=p.workers()&&days==total)adjusted+=Long.signum(target-p.workers());
                wanted[i]=Math.min(capacity,Math.max(0,adjusted));sum+=wanted[i];
            }
            if(sum>old.laborForce()){
                long used=0;for(int i=0;i<wanted.length;i++){wanted[i]=scale(wanted[i],old.laborForce(),sum);used+=wanted[i];}
                for(int i=0;i<wanted.length&&used<old.laborForce();i++,used++)wanted[i]++;
            }
            long real=0,nominal=0,jobs=0,pub=0,cons=0,tax=0,div=0;long[] sectorValues=new long[3];
            for(int i=0;i<cells.size();i++){
                Producer p=cells.get(i);FirmReport f=settleFirm(w,p,wanted[i],current,month,days,total);
                real+=f.realValue();nominal+=f.valueAdded();jobs+=f.workers();sectorValues[p.sector().ordinal()]+=f.valueAdded();
                if(p.ownership()==Ownership.PUBLIC)pub+=f.valueAdded();
                cons+=scale(f.wages()-f.payrollTax(),72,100);tax+=f.businessTax()+f.payrollTax();div+=f.dividends();
            }
            allocateTax(w,leafId,tax,taxes);
            dividends.merge(town.parentId(),div,Long::sum);
            leafReports.put(leafId,new Snapshot(leafId,month,days,town.population(),old.laborForce(),jobs,real,nominal,sectorValues[0],sectorValues[1],sectorValues[2],pub,cons,tax,div,price,wage,demand));
        }
        rollup(w,leafReports,true);
        settleTreasuries(w,month,days,total,taxes,dividends);
        Snapshot n=report(w,countryId(w));
        w.log(EventKind.ECONOMY,0,"宏观月报 "+month+"：实际产出按地区汇总，失业率 "+String.format(Locale.ROOT,"%.1f%%",n.unemployment())+"，物价指数 "+String.format(Locale.ROOT,"%.2f",n.price()/100.0)+"。");
    }
    private static int publicDemand(World w,Region town){
        FiscalReport townFlow=lastFiscal(w,town.id()),countyFlow=lastFiscal(w,town.parentId());
        if(townFlow==null||countyFlow==null||townFlow.days()==0)return 0;
        Region county=w.regions.get(town.parentId());
        long townPer=(townFlow.operations()+townFlow.investment())/town.population();
        long countyPer=(countyFlow.operations()+countyFlow.investment())/county.population();
        long current=(townPer+countyPer)*townFlow.month().lengthOfMonth()/townFlow.days();
        long expected=scale(spendingPerPerson(RegionKind.TOWNSHIP)+spendingPerPerson(RegionKind.COUNTY),priceIndex(w,town.id()),10000);
        return expected==0?0:clamp((int)((current-expected)*100/expected),-30,30);
    }
    private static int sampleStrain(World w,long county){
        int count=0,strained=0;
        for(Person p:w.persons.values())if(p.regionId()==county){
            count++;if(w.accounts.get(p.id()).arrears()>0||w.accounts.get(p.householdId()).arrears()>0)strained++;
        }
        return count==0?0:strained*100/count;
    }
    private static FirmReport settleFirm(World w,Producer p,long workers,Leaf l,LocalDate month,int days,int total){
        Sector s=p.sector();int productivity=clamp(p.productivity()+(12+Governance.productivityEffect(w,p.regionId()))*days/total,6000,20000);
        long real=apportion(scale(scale(workers*s.valuePerWorker,productivity,10000),clamp(10000+(l.demand()-10000)/4,8500,11500),10000),days,total);
        long va=scale(real,l.price(),10000),sales=scale(va,100,s.valueShare),inputs=sales-va;
        long wages=apportion(scale(workers*s.wagePerWorker,l.wage(),10000),days,total);
        long depreciation=apportion(p.capital()/300,days,total),interest=apportion(p.debt()/250,days,total);
        long valueTax=scale(va,5,100),before=va-wages-valueTax-interest-depreciation;
        long profitTax=scale(Math.max(0,before),20,100),businessTax=valueTax+profitTax,payrollTax=wages/50;
        long profit=before-profitTax,div=p.ownership()==Ownership.PUBLIC?scale(Math.max(0,profit),15,100):0;
        long operating=va-wages-businessTax-interest-div;
        long investment=Math.min(scale(Math.max(0,profit),p.ownership()==Ownership.PUBLIC?36:30,100),Math.max(0,p.cash()+operating));
        long available=p.cash()+operating-investment;
        long borrowing=Math.max(0,-available),repayment=Math.min(p.debt(),Math.min(p.debt()/36,Math.max(0,available-wages)));
        long closingCash=available+borrowing-repayment,closingDebt=p.debt()+borrowing-repayment,closingCapital=p.capital()-depreciation+investment;
        Producer updated=new Producer(p.id(),p.organizationId(),p.regionId(),p.name(),s,p.ownership(),p.normalWorkers(),workers,productivity,closingCapital,closingCash,closingDebt);
        w.producers.put(p.id(),updated);
        FirmReport f=new FirmReport(p.id(),month,days,workers,real,va,sales,inputs,wages,businessTax,payrollTax,interest,depreciation,profit,div,investment,borrowing,repayment,p.capital(),p.cash(),p.debt(),closingCapital,closingCash,closingDebt);
        w.firmHistory.add(f);return f;
    }
    private static void allocateTax(World w,long leaf,long tax,Map<Long,Long> receipts){
        int[] shares={20,35,15,15,15};long remaining=tax;Region r=w.regions.get(leaf);
        for(int i=0;i<shares.length;i++){
            long amount=i==shares.length-1?remaining:scale(tax,shares[i],100);
            receipts.merge(r.id(),amount,Long::sum);remaining-=amount;r=w.regions.get(r.parentId());
        }
    }
    private static long spendingPerPerson(RegionKind kind){return switch(kind){
        case COUNTRY->10_000;case PROVINCE->7_000;case CITY->5_000;case COUNTY->11_000;case TOWNSHIP->8_000;
    };}
    private static void settleTreasuries(World w,LocalDate month,int days,int total,Map<Long,Long> taxes,Map<Long,Long> dividends){
        Map<Long,Long> in=new HashMap<>(),out=new HashMap<>();
        for(Region r:w.regions.values()){
            List<Region> children=new ArrayList<>();for(Region child:w.regions.values())if(child.parentId()==r.id())children.add(child);
            if(children.isEmpty())continue;
            long amount=taxes.getOrDefault(r.id(),0L)/10,remaining=amount;out.put(r.id(),amount);
            for(int i=0;i<children.size();i++){
                Region c=children.get(i);long transfer=i==children.size()-1?remaining:scale(amount,c.population(),r.population());
                in.merge(c.id(),transfer,Long::sum);remaining-=transfer;
            }
        }
        for(Region r:w.regions.values()){
            long id=r.id();Treasury t=w.treasuries.get(id);long tax=taxes.getOrDefault(id,0L),div=dividends.getOrDefault(id,0L),tin=in.getOrDefault(id,0L),tout=out.getOrDefault(id,0L);
            long spending=apportion(scale(r.population()*spendingPerPerson(r.kind()),priceIndex(w,id),10000),days,total);
            Governance.Spend allocation=Governance.allocate(w,id,month,days,total,spending,t.debt()>Math.max(1,tax)*36L);
            long operations=allocation.operations(),investment=allocation.investment();
            long interest=apportion(t.debt()/333,days,total);
            long available=t.cash()+tax+div+tin-tout-operations-investment-interest;
            long borrowing=Math.max(0,-available),reserve=r.population()*10_000L;
            long repayment=Math.min(t.debt(),Math.min(t.debt()/48,Math.max(0,available-reserve)));
            long cash=available+borrowing-repayment,debt=t.debt()+borrowing-repayment;
            w.treasuries.put(id,new Treasury(id,cash,debt));
            w.fiscalHistory.add(new FiscalReport(id,month,days,t.cash(),t.debt(),tax,div,tin,tout,operations,investment,interest,borrowing,repayment,cash,debt));
        }
    }
    static void validate(World w,Set<Long> used){
        if(w.economyStarted==null||w.economyStarted.isAfter(w.date()))throw new IllegalStateException("经济起始时间无效");
        Set<Long> expected=new HashSet<>();
        for(Region r:w.regions.values())if(r.kind()==RegionKind.TOWNSHIP)expected.add(r.id());
        if(!w.economicLeaves.keySet().equals(expected)||!w.treasuries.keySet().equals(w.regions.keySet())||!w.macroLatest.keySet().equals(w.regions.keySet()))throw new IllegalStateException("宏观区域缺失");
        Set<Long> orgs=new HashSet<>();Map<Long,Long> jobs=new HashMap<>();
        for(var item:w.producers.entrySet()){
            Producer p=item.getValue();
            if(item.getKey()!=p.id()||p.id()<=0||!used.add(p.id())||!expected.contains(p.regionId())||p.sector()==null||p.ownership()==null||p.normalWorkers()<0||p.workers()<0||p.capital()<0||p.cash()<0||p.debt()<0||p.productivity()<6000||p.productivity()>20000)
                throw new IllegalStateException("企业状态无效");
            if(p.organizationId()!=0){
                Organization o=w.organizations.get(p.organizationId());
                if(o==null||o.kind()!=OrgKind.ENTERPRISE||!within(w,p.regionId(),o.regionId())||!orgs.add(o.id()))throw new IllegalStateException("企业组织映射无效");
            }
            jobs.merge(p.regionId(),p.workers(),Long::sum);
        }
        for(Organization o:w.organizations.values())if(o.kind()==OrgKind.ENTERPRISE&&!orgs.contains(o.id()))throw new IllegalStateException("工商企业缺失");
        for(Leaf l:w.economicLeaves.values()){
            if(l.laborForce()<0||l.laborForce()>w.regions.get(l.regionId()).population()||jobs.getOrDefault(l.regionId(),0L)>l.laborForce()||l.price()<6000||l.price()>30000||l.wage()<6000||l.wage()>30000||l.demand()<7500||l.demand()>13000)
                throw new IllegalStateException("劳动力或指数无效");
        }
        Map<Long,FirmReport> lastFirm=new HashMap<>();Map<LocalDate,long[]> firmTotals=new HashMap<>();
        Map<LocalDate,Map<Long,long[]>> leafTotals=new HashMap<>();
        for(FirmReport f:w.firmHistory){
            if(!w.producers.containsKey(f.producerId())||!validPeriod(w,f.month(),f.days())||f.workers()<0||f.realValue()<0||f.valueAdded()<0||f.sales()<0||f.inputs()<0||f.wages()<0||f.businessTax()<0||f.payrollTax()<0||f.payrollTax()>f.wages()||f.dividends()<0||f.interest()<0||f.depreciation()<0||f.investment()<0||f.borrowing()<0||f.repayment()<0||f.openingCapital()<0||f.openingCash()<0||f.openingDebt()<0||f.closingCapital()<0||f.closingCash()<0||f.closingDebt()<0)
                throw new IllegalStateException("企业报表字段无效");
            if(f.sales()-f.inputs()!=f.valueAdded()||f.profit()!=f.valueAdded()-f.wages()-f.businessTax()-f.interest()-f.depreciation()||
                f.closingCapital()!=f.openingCapital()-f.depreciation()+f.investment()||f.closingDebt()!=f.openingDebt()+f.borrowing()-f.repayment()||
                f.closingCash()!=f.openingCash()+f.valueAdded()-f.wages()-f.businessTax()-f.interest()-f.dividends()-f.investment()+f.borrowing()-f.repayment())
                throw new IllegalStateException("企业账目不平衡");
            FirmReport old=lastFirm.put(f.producerId(),f);
            if(old!=null&&(!old.month().plusMonths(1).equals(f.month())||old.closingCash()!=f.openingCash()||old.closingDebt()!=f.openingDebt()||old.closingCapital()!=f.openingCapital()))throw new IllegalStateException("企业历史不连续");
            long[] t=firmTotals.computeIfAbsent(f.month(),m->new long[5]);t[0]+=f.valueAdded();t[1]+=f.realValue();t[2]+=f.businessTax()+f.payrollTax();t[3]+=f.dividends();t[4]++;
            Producer producer=w.producers.get(f.producerId());
            long[] region=leafTotals.computeIfAbsent(f.month(),m->new HashMap<>()).computeIfAbsent(producer.regionId(),v->new long[10]);
            region[0]+=f.realValue();region[1]+=f.valueAdded();region[2]+=f.workers();region[3+producer.sector().ordinal()]+=f.valueAdded();
            if(producer.ownership()==Ownership.PUBLIC)region[6]+=f.valueAdded();
            region[7]+=scale(f.wages()-f.payrollTax(),72,100);region[8]+=f.businessTax()+f.payrollTax();region[9]+=f.dividends();
        }
        for(Producer p:w.producers.values()){
            FirmReport f=lastFirm.get(p.id());
            if(f!=null&&(p.cash()!=f.closingCash()||p.debt()!=f.closingDebt()||p.capital()!=f.closingCapital()||p.workers()!=f.workers()))throw new IllegalStateException("企业期末状态不符");
        }
        Map<Long,FiscalReport> lastTreasury=new HashMap<>();Map<LocalDate,long[]> fiscalTotals=new HashMap<>();
        for(FiscalReport f:w.fiscalHistory){
            if(!w.treasuries.containsKey(f.regionId())||!validPeriod(w,f.month(),f.days())||f.openingCash()<0||f.openingDebt()<0||f.tax()<0||f.dividends()<0||f.transferIn()<0||f.transferOut()<0||f.operations()<0||f.investment()<0||f.interest()<0||f.borrowing()<0||f.repayment()<0||f.closingCash()<0||f.closingDebt()<0||
                f.closingCash()!=f.openingCash()+f.balance()+f.borrowing()-f.repayment()||f.closingDebt()!=f.openingDebt()+f.borrowing()-f.repayment())
                throw new IllegalStateException("财政账目不平衡");
            FiscalReport old=lastTreasury.put(f.regionId(),f);
            if(old!=null&&(!old.month().plusMonths(1).equals(f.month())||old.closingCash()!=f.openingCash()||old.closingDebt()!=f.openingDebt()))throw new IllegalStateException("财政历史不连续");
            long[] t=fiscalTotals.computeIfAbsent(f.month(),m->new long[5]);t[0]+=f.tax();t[1]+=f.dividends();t[2]+=f.transferIn();t[3]+=f.transferOut();t[4]++;
        }
        for(Treasury t:w.treasuries.values()){
            FiscalReport f=lastTreasury.get(t.regionId());
            if(t.cash()<0||t.debt()<0||f!=null&&(t.cash()!=f.closingCash()||t.debt()!=f.closingDebt()))throw new IllegalStateException("国库余额无效");
        }
        Map<Long,Snapshot> last=new HashMap<>();
        Map<LocalDate,Map<Long,Snapshot>> periods=new LinkedHashMap<>();
        for(Snapshot s:w.macroHistory){
            validateSnapshot(w,s);
            if(!validPeriod(w,s.month(),s.days())||periods.computeIfAbsent(s.month(),m->new HashMap<>()).put(s.regionId(),s)!=null)throw new IllegalStateException("重复宏观报告");
            Snapshot p=last.put(s.regionId(),s);if(p!=null&&!p.month().plusMonths(1).equals(s.month()))throw new IllegalStateException("宏观历史不连续");
        }
        for(var period:periods.entrySet()){
            Map<Long,Snapshot> snapshots=period.getValue();if(!snapshots.keySet().equals(w.regions.keySet()))throw new IllegalStateException("月报覆盖不全");
            validateAggregation(w,snapshots);
            for(long leaf:expected){
                Snapshot s=snapshots.get(leaf);long[] v=leafTotals.get(period.getKey()).get(leaf);
                if(v==null||!Arrays.equals(v,new long[]{s.realGdp(),s.nominalGdp(),s.employed(),s.agriculture(),s.industry(),s.services(),s.publicGdp(),s.consumption(),s.tax(),s.dividends()}))
                    throw new IllegalStateException("乡镇产业账目不一致");
            }
            Snapshot n=snapshots.get(countryId(w));long[] f=firmTotals.get(period.getKey()),t=fiscalTotals.get(period.getKey());
            if(f==null||t==null||f[4]!=w.producers.size()||t[4]!=w.regions.size()||n.nominalGdp()!=f[0]||n.realGdp()!=f[1]||n.tax()!=f[2]||n.dividends()!=f[3]||t[0]!=f[2]||t[1]!=f[3]||t[2]!=t[3])throw new IllegalStateException("全国生产与财政汇总不一致");
        }
        if(!firmTotals.keySet().equals(periods.keySet())||!fiscalTotals.keySet().equals(periods.keySet()))throw new IllegalStateException("经济账期缺失");
        for(var e:w.macroLatest.entrySet()){
            Snapshot s=e.getValue();validateSnapshot(w,s);
            if(e.getKey()!=s.regionId()||last.containsKey(s.regionId())&&!last.get(s.regionId()).equals(s)||!last.containsKey(s.regionId())&&s.days()!=0)
                throw new IllegalStateException("最新经济指标无效");
        }
        validateAggregation(w,w.macroLatest);
        for(Leaf l:w.economicLeaves.values()){
            Snapshot s=w.macroLatest.get(l.regionId());
            if(s.employed()!=jobs.getOrDefault(l.regionId(),0L)||s.laborForce()!=l.laborForce()||s.price()!=l.price()||s.wage()!=l.wage()||s.demand()!=l.demand())throw new IllegalStateException("地区经济状态不符");
        }
    }
    private static boolean validPeriod(World w,LocalDate month,int days){
        if(month==null||month.getDayOfMonth()!=1||!month.isBefore(w.date().withDayOfMonth(1))||days<1||days>month.lengthOfMonth())return false;
        LocalDate from=w.economyStarted.isAfter(month)?w.economyStarted:month;
        return days==month.plusMonths(1).toEpochDay()-from.toEpochDay();
    }
    private static void validateSnapshot(World w,Snapshot s){
        Region r=w.regions.get(s.regionId());
        if(r==null||s.month()==null||s.days()<0||s.population()!=r.population()||s.laborForce()<0||s.laborForce()>s.population()||s.employed()<0||s.employed()>s.laborForce()||s.realGdp()<0||s.nominalGdp()<0||s.agriculture()<0||s.industry()<0||s.services()<0||s.agriculture()+s.industry()+s.services()!=s.nominalGdp()||s.publicGdp()<0||s.publicGdp()>s.nominalGdp()||s.consumption()<0||s.tax()<0||s.dividends()<0)
            throw new IllegalStateException("经济指标无效");
    }
    private static void validateAggregation(World w,Map<Long,Snapshot> reports){
        for(Region r:w.regions.values()){
            long[] sum=new long[12];int children=0;
            for(Region c:w.regions.values())if(c.parentId()==r.id()){
                children++;Snapshot s=reports.get(c.id());long[] v=values(s);for(int i=0;i<v.length;i++)sum[i]+=v[i];
            }
            if(children>0&&!Arrays.equals(sum,values(reports.get(r.id()))))throw new IllegalStateException("区域经济汇总不守恒");
        }
    }
    private static long[] values(Snapshot s){return new long[]{s.population(),s.laborForce(),s.employed(),s.realGdp(),s.nominalGdp(),s.agriculture(),s.industry(),s.services(),s.publicGdp(),s.consumption(),s.tax(),s.dividends()};}
}
