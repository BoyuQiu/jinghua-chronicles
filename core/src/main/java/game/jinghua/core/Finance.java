package game.jinghua.core;

import java.time.LocalDate;
import java.util.*;
import static game.jinghua.core.World.*;
import static game.jinghua.core.PersonLife.*;

/** Fictional economy. Monetary values are integer cents, not real financial advice. */
public final class Finance {
    private Finance(){}
    public enum Budget {
        FRUGAL("节俭",28_00), NORMAL("普通",48_00), COMFORT("舒适",78_00);
        public final String label; public final long dailyCost;
        Budget(String label,long dailyCost){this.label=label;this.dailyCost=dailyCost;}
    }
    public enum Type {
        INCOME("工资 / 养老金"), PERSONAL_TAX("个人所得税"), PERSONAL_COST("个人生活费"), HOUSEHOLD_COST("共同生活费"),
        CONTRIBUTION("家庭资金划转"), BUY("购入投资"), SELL("赎回投资"),
        LOAN("借款"), REPAY("偿还负债"), INTEREST("借款利息"), RETURN("投资估值变动"), VENTURE_BUY("购入私人股权"), VENTURE_SELL("退出私人投资"), VENTURE_DIVIDEND("私人投资分红"), LIFE_COST("医疗与家庭事件支出"), CHILD_SUPPORT("子女抚养费");
        public final String label;Type(String label){this.label=label;}
    }
    public record Account(long ownerId,long cashAssetId,long fundAssetId,long openingCash,
                          long loan,long arrears,Budget budget,long accruedIncome,long accruedCost,int accrualDays) {}
    /** One journal entry may affect two accounts (family transfer); no duplicate cash records. */
    public record Entry(long id,LocalDate date,Type type,long ownerId,long cashDelta,long fundDelta,
                        long loanDelta,long arrearsDelta,long otherOwnerId,long otherCashDelta) {}
    static void initialize(World w){
        for(Person p:w.persons.values())initializeAccount(w,p.id(),OwnerKind.PERSON,"个人存款");
        for(Household h:w.households.values())initializeAccount(w,h.id(),OwnerKind.HOUSEHOLD,"家庭储备金");
    }
    static void newPerson(World w,long id){initializeAccount(w,id,OwnerKind.PERSON,"个人存款");}
    static void newHousehold(World w,long id){initializeAccount(w,id,OwnerKind.HOUSEHOLD,"家庭储备金");}
    private static void initializeAccount(World w,long id,OwnerKind kind,String cashName){
        Asset existing=w.assets.values().stream().filter(a->a.ownerKind()==kind&&a.ownerId()==id&&a.name().equals(cashName)).findFirst().orElse(null);
        long cash=existing==null?addAsset(w,kind,id,cashName,0):existing.id();
        long fund=addAsset(w,kind,id,"综合投资基金",0);
        w.accounts.put(id,new Account(id,cash,fund,w.assets.get(cash).cents(),0,0,Budget.NORMAL,0,0,0));
    }
    private static long addAsset(World w,OwnerKind kind,long owner,String name,long cents){
        long id=w.allocate();w.assets.put(id,new Asset(id,name,kind,owner,cents));return id;
    }
    private static Account account(World w,long id){
        Account a=w.accounts.get(id);if(a==null)throw new IllegalArgumentException("没有此金融账户");return a;
    }
    public static long cash(World w,long id){return w.assets.get(account(w,id).cashAssetId()).cents();}
    public static long fund(World w,long id){return w.assets.get(account(w,id).fundAssetId()).cents();}
    public static long liabilities(World w,long id){Account a=account(w,id);return Math.addExact(a.loan(),a.arrears());}
    public static long netWorth(World w,long id){
        OwnerKind kind=w.persons.containsKey(id)?OwnerKind.PERSON:OwnerKind.HOUSEHOLD;
        long assets=w.assets.values().stream().filter(a->a.ownerId()==id&&a.ownerKind()==kind).mapToLong(Asset::cents).sum();
        return Math.subtractExact(assets,liabilities(w,id));
    }
    private static Account update(Account a,long loan,long arrears,Budget budget,long inc,long cost,int days){
        return new Account(a.ownerId(),a.cashAssetId(),a.fundAssetId(),a.openingCash(),loan,arrears,budget,inc,cost,days);
    }
    private static void setAsset(World w,long asset,long delta){
        Asset a=w.assets.get(asset);long value=Math.addExact(a.cents(),delta);
        if(value<0)throw new IllegalStateException("资产余额不足");
        w.assets.put(asset,new Asset(a.id(),a.name(),a.ownerKind(),a.ownerId(),value));
    }
    private static void post(World w,Type type,long id,long cash,long fund,long loan,long arrears,long other,long otherCash){
        if(cash==0&&fund==0&&loan==0&&arrears==0&&otherCash==0)return;
        Account a=account(w,id);
        long newCash=Math.addExact(cash(w,id),cash),newFund=Math.addExact(fund(w,id),fund),
            newLoan=Math.addExact(a.loan(),loan),newArrears=Math.addExact(a.arrears(),arrears);
        if(newCash<0||newFund<0||newLoan<0||newArrears<0||other!=0&&Math.addExact(cash(w,other),otherCash)<0)
            throw new IllegalArgumentException("余额不足");
        long eventId=w.allocate();
        if(cash!=0)setAsset(w,a.cashAssetId(),cash);
        if(fund!=0)setAsset(w,a.fundAssetId(),fund);
        if(other!=0&&otherCash!=0)setAsset(w,account(w,other).cashAssetId(),otherCash);
        if(loan!=0||arrears!=0)w.accounts.put(id,update(a,newLoan,newArrears,a.budget(),a.accruedIncome(),a.accruedCost(),a.accrualDays()));
        w.journal.add(new Entry(eventId,w.date(),type,id,cash,fund,loan,arrears,other,otherCash));
    }
    private static void post(World w,Type type,long id,long cash,long fund,long loan,long arrears){post(w,type,id,cash,fund,loan,arrears,0,0);}
    static long ventureCash(World w,long id,Type type,long amount){
        if(!w.persons.containsKey(id)||amount==0||type!=Type.VENTURE_BUY&&type!=Type.VENTURE_SELL&&type!=Type.VENTURE_DIVIDEND||
            type==Type.VENTURE_BUY&&amount>=0||type!=Type.VENTURE_BUY&&amount<=0)throw new IllegalArgumentException("私人投资交易无效");
        post(w,type,id,amount,0,0,0);return w.journal.get(w.journal.size()-1).id();
    }
    public static long dailyWage(World w,long id){
        Profile p=w.profile(id);
        long base=switch(p.occupation()){
            case OFFICE->22_000;case TECHNICIAN->32_000;case TEACHER->25_000;case INDEPENDENT->26_000;
            case PUBLIC_POST->Bureaucracy.dailyBaseWage(w,id);case RETIRED->10_000;case JOBSEEKER,CHILD,STUDENT->0;
        };
        long workRegion=w.persons.get(id).regionId();
        long post=Bureaucracy.currentPosition(w,id);
        if(post!=0)workRegion=w.organizations.get(w.positions.get(post).organizationId()).regionId();
        return base==0||p.occupation()==Occupation.RETIRED?base:Economy.indexedWage(w,workRegion,base+(p.knowledge()+p.administration())*35L);
    }
    public static long borrowingLimit(World w,long id){
        Profile p=w.profile(id);long monthly=dailyWage(w,id)*(p.occupation()==Occupation.RETIRED?30:20);
        return Math.min(6_000_000L,monthly*6);
    }
    static void day(World w){
        Map<Long,Integer> members=new HashMap<>();Map<Long,Long> childCosts=new HashMap<>();
        for(Person p:w.persons.values()){
            long id=p.id();Account a=account(w,id);Profile profile=w.profile(id);
            long income=profile.occupation()==Occupation.RETIRED||profile.lastAction()==Action.WORK?dailyWage(w,id):0;
            w.accounts.put(id,update(a,a.loan(),a.arrears(),a.budget(),Math.addExact(a.accruedIncome(),income),
                Math.addExact(a.accruedCost(),FamilyLife.dependent(w,id)?0:Economy.indexedCost(w,p.regionId(),a.budget().dailyCost)),a.accrualDays()+1));
            PersonLife.budgetEffect(w,id,a.budget());
            members.merge(p.householdId(),1,Integer::sum);
            if(FamilyLife.dependent(w,id))childCosts.merge(p.householdId(),FamilyLife.childDailyCost(w,id),Long::sum);
        }
        for(Household h:w.households.values()){
            Account a=account(w,h.id());int n=members.getOrDefault(h.id(),0);
            long cost=n==0?0:Economy.indexedCost(w,h.regionId(),4500+1500L*n+childCosts.getOrDefault(h.id(),0L));
            w.accounts.put(h.id(),update(a,a.loan(),a.arrears(),a.budget(),0,Math.addExact(a.accruedCost(),cost),a.accrualDays()+1));
        }
    }
    private static void charge(World w,long id,long amount,Type type){
        long paid=Math.min(cash(w,id),amount);
        post(w,type,id,-paid,0,0,amount-paid);
    }
    static long lifeCost(World w,long owner,long amount){if(amount<=0)throw new IllegalArgumentException("生活支出金额无效");charge(w,owner,amount,Type.LIFE_COST);return w.journal.get(w.journal.size()-1).id();}
    private static void repayInternal(World w,long id,long amount){
        if(amount<=0)return;Account a=account(w,id);
        long paid=Math.min(amount,Math.min(cash(w,id),liabilities(w,id)));
        long arrears=Math.min(paid,a.arrears());
        post(w,Type.REPAY,id,-paid,0,-(paid-arrears),-arrears);
    }
    private static void transfer(World w,long person,long household,long amount){
        if(amount==0)return;
        post(w,Type.CONTRIBUTION,person,-amount,0,0,0,household,amount);
    }
    static void childSupport(World w,long payer,long household,long amount){
        if(amount<=0||!FamilyLife.supportEligibleOn(w,payer,household,w.date()))throw new IllegalArgumentException("子女抚养流水无效");
        post(w,Type.CHILD_SUPPORT,payer,-amount,0,0,0,household,amount);
    }
    private static void reset(World w,long id){
        Account a=account(w,id);
        w.accounts.put(id,update(a,a.loan(),a.arrears(),a.budget(),0,0,0));
    }
    /** All settlement for elapsed days occurs at the first day of the next month. */
    static void month(World w){
        long player=w.playerId();Account original=account(w,player);
        long playerIncome=original.accruedIncome(),playerCost=original.accruedCost();
        int basisPoints=Economy.fundReturn(w,new Random(w.seed()^w.date().toEpochDay()*0x9E3779B97F4A7C15L).nextInt(601)-300);
        for(Person p:w.persons.values()){
            long id=p.id();Account a=account(w,id);
            post(w,Type.INCOME,id,a.accruedIncome(),0,0,0);
            post(w,Type.PERSONAL_TAX,id,-Economy.personalTax(a.accruedIncome()),0,0,0);
            charge(w,id,a.accruedCost(),Type.PERSONAL_COST);
        }
        // Settle shared costs against the adult roster that lived in the household.
        for(Household h:w.households.values())settleHousehold(w,h.id());
        for(Account start:new ArrayList<>(w.accounts.values())){
            long id=start.ownerId();
            long instrument=fund(w,id);long change=instrument*basisPoints/10_000;
            post(w,Type.RETURN,id,0,change,0,0);
            Account a=account(w,id);long interest=a.loan()/200; // game-only fixed 0.5% monthly
            post(w,Type.INTEREST,id,0,0,interest,0);
            long surplus=Math.max(0,cash(w,id)-30_000);
            a=account(w,id);long due=Math.min(liabilities(w,id),a.arrears()+(a.loan()==0?0:Math.max(15_000,a.loan()/24)));
            repayInternal(w,id,Math.min(surplus,due));
            if(w.persons.containsKey(id)){
                if(id!=player&&!FamilyLife.dependent(w,id))manageNpcPortfolio(w,id);
                boolean strained=account(w,id).arrears()>0||account(w,w.persons.get(id).householdId()).arrears()>0;
                PersonLife.financialPressure(w,id,strained);
                if(id!=player){
                    Account now=account(w,id);Budget b=strained||cash(w,id)<150_000?Budget.FRUGAL:Budget.NORMAL;
                    w.accounts.put(id,update(now,now.loan(),now.arrears(),b,now.accruedIncome(),now.accruedCost(),now.accrualDays()));
                }
            }
            reset(w,id);
        }
        w.log(EventKind.FINANCE,player,"月度结算：收入 "+yuan(playerIncome)+"元，个人生活费 "+yuan(playerCost)+"元；现金 "+yuan(cash(w,player))+"元，负债 "+yuan(liabilities(w,player))+"元。");
    }
    static void settleHousehold(World w,long id){
        Account a=account(w,id);if(a.accruedCost()==0){repayInternal(w,id,a.arrears());reset(w,id);return;}
        List<Long> payers=new ArrayList<>();
        for(Person p:w.persons.values())if(p.householdId()==id&&!FamilyLife.dependent(w,p.id()))payers.add(p.id());
        if(!payers.isEmpty()){
            long per=a.accruedCost()/payers.size(),rem=a.accruedCost()%payers.size();
            for(int i=0;i<payers.size();i++){long p=payers.get(i),share=per+(i<rem?1:0);transfer(w,p,id,Math.min(share,Math.max(0,cash(w,p)-30_000)));}
        }
        charge(w,id,a.accruedCost(),Type.HOUSEHOLD_COST);repayInternal(w,id,account(w,id).arrears());reset(w,id);
    }
    private static void manageNpcPortfolio(World w,long id){
        Account a=account(w,id);
        long reserve=150_000, liquid=cash(w,id), investments=fund(w,id);
        if(investments>0 && (liquid<reserve || a.arrears()>0)){
            long needed=Math.max(0,reserve-liquid)+a.arrears();
            long sell=Math.min(investments,needed);
            post(w,Type.SELL,id,sell,-sell,0,0);
            repayInternal(w,id,Math.min(account(w,id).arrears(),Math.max(0,cash(w,id)-reserve)));
        }else if(liabilities(w,id)==0&&liquid>1_000_000){
            long buy=Math.min(500_000,(liquid-1_000_000)/5);
            post(w,Type.BUY,id,-buy,buy,0,0);
        }
    }
    private static String yuan(long cents){return String.format(Locale.ROOT,"%d.%02d",cents/100,Math.abs(cents%100));}
    private static void positive(long amount){if(amount<=0||amount>100_000_000L)throw new IllegalArgumentException("请输入0到100万元以内的正金额");}
    /** Player commands only; account owner is derived, never supplied from UI. */
    public static void budget(World w,Budget b){
        Objects.requireNonNull(b);Account a=account(w,w.playerId());
        w.accounts.put(a.ownerId(),update(a,a.loan(),a.arrears(),b,a.accruedIncome(),a.accruedCost(),a.accrualDays()));w.validate();
    }
    public static void contribute(World w,long amount){positive(amount);if(amount>cash(w,w.playerId()))throw new IllegalArgumentException("个人现金不足");transfer(w,w.playerId(),w.player().householdId(),amount);w.validate();}
    public static void payHouseholdArrears(World w,long amount){
        positive(amount);
        long player=w.playerId(), household=w.player().householdId();
        if(amount>cash(w,player)||amount>account(w,household).arrears())
            throw new IllegalArgumentException("金额超过个人现金或家庭欠费余额");
        transfer(w,player,household,amount);
        repayInternal(w,household,amount);
        w.validate();
    }
    public static void buy(World w,long amount){positive(amount);long id=w.playerId();if(amount>cash(w,id))throw new IllegalArgumentException("个人现金不足");post(w,Type.BUY,id,-amount,amount,0,0);w.validate();}
    public static void sell(World w,long amount){positive(amount);long id=w.playerId();if(amount>fund(w,id))throw new IllegalArgumentException("持有投资余额不足");post(w,Type.SELL,id,amount,-amount,0,0);w.validate();}
    public static void borrow(World w,long amount){
        positive(amount);long id=w.playerId();Account a=account(w,id);
        if(a.arrears()>0||amount>Math.max(0,borrowingLimit(w,id)-a.loan()))throw new IllegalArgumentException("超出信用额度或存在生活费欠缴");
        post(w,Type.LOAN,id,amount,0,amount,0);w.validate();
    }
    public static void repay(World w,long amount){
        positive(amount);long id=w.playerId();
        if(amount>cash(w,id)||amount>liabilities(w,id))throw new IllegalArgumentException("还款超过现金或欠款余额");
        repayInternal(w,id,amount);w.validate();
    }
    public static List<Entry> entries(World w,long id,int limit){
        if(limit<1||limit>1000)throw new IllegalArgumentException("流水查询范围无效");
        List<Entry> result=new ArrayList<>();
        for(int i=w.journal.size()-1;i>=0&&result.size()<limit;i--){Entry e=w.journal.get(i);if(e.ownerId()==id||e.otherOwnerId()==id)result.add(e);}
        return result;
    }
    static void validate(World w,Set<Long> used){
        Set<Long> expected=new HashSet<>(w.persons.keySet());expected.addAll(w.households.keySet());
        if(!w.accounts.keySet().equals(expected))throw new IllegalStateException("金融账户缺失");
        Map<Long,long[]> balances=new HashMap<>();Set<Long> assetIds=new HashSet<>();
        for(var x:w.accounts.entrySet()){
            Account a=x.getValue();long id=x.getKey();
            if(a.ownerId()!=id||a.openingCash()<0||a.loan()<0||a.arrears()<0||a.accruedIncome()<0||a.accruedCost()<0||a.accrualDays()<0||a.accrualDays()>31||a.budget()==null)
                throw new IllegalStateException("账户数据无效");
            OwnerKind kind=w.persons.containsKey(id)?OwnerKind.PERSON:OwnerKind.HOUSEHOLD;
            for(long assetId:new long[]{a.cashAssetId(),a.fundAssetId()}){
                Asset asset=w.assets.get(assetId);
                if(asset==null||asset.ownerId()!=id||asset.ownerKind()!=kind||!assetIds.add(assetId))throw new IllegalStateException("账户资产引用无效");
            }
            if(kind==OwnerKind.HOUSEHOLD&&a.accruedIncome()!=0)throw new IllegalStateException("家庭工资重复计入");
            balances.put(id,new long[]{a.openingCash(),0,0,0});
        }
        LocalDate previous=LocalDate.MIN;
        FamilyLife.ResidenceHistory residenceHistory=new FamilyLife.ResidenceHistory(w);
        for(Entry e:w.journal){
            if(e.id()<=0||!used.add(e.id())||e.date()==null||e.date().isAfter(w.date())||e.date().isBefore(previous)||!balances.containsKey(e.ownerId())||e.type()==null)
                throw new IllegalStateException("流水引用或时间无效");
            previous=e.date();long c=e.cashDelta(),f=e.fundDelta(),l=e.loanDelta(),a=e.arrearsDelta(),o=e.otherCashDelta();
            boolean ok=switch(e.type()){
                case INCOME->c>0&&f==0&&l==0&&a==0&&w.persons.containsKey(e.ownerId());
                case PERSONAL_TAX->c<0&&f==0&&l==0&&a==0&&w.persons.containsKey(e.ownerId());
                case PERSONAL_COST,HOUSEHOLD_COST->c<=0&&a>=0&&(c<0||a>0)&&f==0&&l==0&&
                    (e.type()==Type.PERSONAL_COST?w.persons.containsKey(e.ownerId()):w.households.containsKey(e.ownerId()));
                case CHILD_SUPPORT->c<0&&o==-c&&f==0&&l==0&&a==0&&residenceHistory.support(e.ownerId(),e.otherOwnerId(),e.date());
                case CONTRIBUTION->c<0&&o==-c&&f==0&&l==0&&a==0&&w.persons.containsKey(e.ownerId())&&residenceHistory.member(e.ownerId(),e.otherOwnerId(),e.date());
                case BUY->c<0&&f==-c&&l==0&&a==0;
                case SELL->c>0&&f==-c&&l==0&&a==0;
                case LOAN->c>0&&l==c&&f==0&&a==0;
                case REPAY->c<0&&l<=0&&a<=0&&c==l+a&&f==0;
                case INTEREST->l>0&&c==0&&f==0&&a==0;
                case RETURN->f!=0&&c==0&&l==0&&a==0;
                case LIFE_COST->c<=0&&a>=0&&(c<0||a>0)&&f==0&&l==0;
                case VENTURE_BUY,VENTURE_SELL,VENTURE_DIVIDEND->(e.type()==Type.VENTURE_BUY?c<0:c>0)&&f==0&&l==0&&a==0&&w.persons.containsKey(e.ownerId());
            };
            if(!ok||e.type()!=Type.CONTRIBUTION&&e.type()!=Type.CHILD_SUPPORT&&(e.otherOwnerId()!=0||o!=0))throw new IllegalStateException("流水方向不平衡");
            add(balances.get(e.ownerId()),c,f,l,a);
            if(e.otherOwnerId()!=0){long[] other=balances.get(e.otherOwnerId());if(other==null)throw new IllegalStateException("家庭账户不存在");add(other,o,0,0,0);}
        }
        for(Account a:w.accounts.values()){
            long[] v=balances.get(a.ownerId());
            if(v[0]!=cash(w,a.ownerId())||v[1]!=fund(w,a.ownerId())||v[2]!=a.loan()||v[3]!=a.arrears())
                throw new IllegalStateException("流水与期末余额不一致");
        }
    }
    private static void add(long[] v,long c,long f,long l,long a){
        long[] d={c,f,l,a};for(int i=0;i<4;i++){v[i]=Math.addExact(v[i],d[i]);if(v[i]<0)throw new IllegalStateException("历史余额为负");}
    }
}
