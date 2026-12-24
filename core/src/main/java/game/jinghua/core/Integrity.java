package game.jinghua.core;

import java.time.LocalDate;
import java.util.*;
import static game.jinghua.core.World.*;

/** Fictional private ventures, asset disclosure, conflict recusals and evidence-based administrative discipline. */
public final class Integrity {
    private Integrity(){}
    public enum VentureKind {SERVICES("本地服务业",Governance.Category.SERVICE), CONSTRUCTION("民营建筑业",Governance.Category.INFRA), INDUSTRY("民营制造业",Governance.Category.INDUSTRY);
        public final String label;public final Governance.Category category;VentureKind(String label,Governance.Category category){this.label=label;this.category=category;}}
    public enum MoveKind {BUY,VALUATION,DIVIDEND,SELL}
    public enum CaseStatus {OPEN("调查中"), WARNING("警告"), REPRIMAND("记过"), DISMISSAL("免职");
        public final String label;CaseStatus(String s){label=s;}}
    public enum ReferralKind {BUDGET("预算审批"),PROJECT("项目审批");public final String label;ReferralKind(String s){label=s;}}
    public enum ReferralStatus {PENDING("待独立审核"), APPROVED("独立审核通过"), REJECTED("未通过");
        public final String label;ReferralStatus(String s){label=s;}}
    public record Stake(long assetId,long owner,long region,VentureKind kind,LocalDate opened,LocalDate closed,long basis){}
    /** Own IDs are unique; transaction ids point to the corresponding general cash journal entry, if any. */
    public record Move(long id,long stakeId,LocalDate date,MoveKind kind,long amount,long journalId){}
    public record Duty(long personId,long positionId,LocalDate due,long declarationId){}
    public record Declaration(long id,long personId,long positionId,LocalDate date,long personalWorth,long householdWorth,List<Long> stakes){
        public Declaration{stakes=Collections.unmodifiableList(new ArrayList<>(stakes));}
    }
    public record Case(long id,long subject,long positionId,LocalDate opened,LocalDate deadline,LocalDate missedDue,LocalDate closed,
                       CaseStatus status,List<Long> evidence,LocalDate promotionBlockedUntil,String reason){
        public Case{evidence=Collections.unmodifiableList(new ArrayList<>(evidence));}
    }
    public record Referral(long id,ReferralKind kind,long referenceId,long actor,long region,LocalDate opened,LocalDate due,LocalDate closed,
                           ReferralStatus status,long reviewer,List<Long> interests,String reason){
        public Referral{interests=Collections.unmodifiableList(new ArrayList<>(interests));}
    }
    static void initialize(World w){w.integrityStarted=w.date();syncDuties(w);}
    public static long value(World w,Stake s){return w.assets.get(s.assetId()).cents();}
    public static List<Stake> stakes(World w,long owner){
        List<Stake> a=new ArrayList<>();for(Stake s:w.stakes.values())if(s.owner()==owner&&s.closed()==null)a.add(s);return a;
    }
    public static List<Stake> householdStakes(World w,long person){
        List<Stake> list=new ArrayList<>();Person p=w.persons.get(person);if(p==null)return list;
        for(Stake s:w.stakes.values())if(s.closed()==null&&w.persons.get(s.owner()).householdId()==p.householdId())list.add(s);return list;
    }
    public static long ventureWorth(World w,long person){return stakes(w,person).stream().mapToLong(s->value(w,s)).sum();}
    public static long dividends(World w,long asset){
        return w.stakeMoves.stream().filter(m->m.stakeId()==asset&&m.kind()==MoveKind.DIVIDEND).mapToLong(Move::amount).sum();
    }
    public static long proceeds(World w,long asset){
        return w.stakeMoves.stream().filter(m->m.stakeId()==asset&&m.kind()==MoveKind.SELL).mapToLong(Move::amount).sum();
    }
    public static long gain(World w,Stake s){return value(w,s)+dividends(w,s.assetId())+proceeds(w,s.assetId())-s.basis();}
    private static boolean contains(World w,long area,long region){
        for(Region r=w.regions.get(region);r!=null;r=w.regions.get(r.parentId()))if(r.id()==area)return true;return false;
    }
    public static List<Region> markets(World w,long person){
        Person p=w.persons.get(person);List<Region> r=new ArrayList<>();
        if(p!=null)for(Region t:w.regions.values())if(t.kind()==RegionKind.COUNTY||t.kind()==RegionKind.TOWNSHIP)r.add(t);
        return r;
    }
    public static String buyBlock(World w,long owner,long area,VentureKind kind,long amount){
        Region r=w.regions.get(area);
        if(!w.persons.containsKey(owner)||w.persons.get(owner).age(w.date())<18||kind==null||r==null||r.kind().ordinal()<RegionKind.COUNTY.ordinal())return "请选择县或乡镇的私人投资";
        if(amount<100_000||amount>5_000_000)return "每笔投资须在1000至50000元之间";
        if(Finance.cash(w,owner)<amount)return "个人现金不足";
        if(stakes(w,owner).size()>=3)return "最多持有3笔地方私人投资";
        if(stakes(w,owner).stream().anyMatch(s->s.region()==area&&s.kind()==kind))return "该地区同类投资已持有";
        return null;
    }
    public static void buy(World w,long region,VentureKind kind,long amount){buy(w,w.playerId(),region,kind,amount);syncDuties(w);w.validate();}
    private static void buy(World w,long actor,long region,VentureKind kind,long amount){
        String why=buyBlock(w,actor,region,kind,amount);if(why!=null)throw new IllegalArgumentException(why);
        long asset=w.allocate();w.assets.put(asset,new Asset(asset,"地方私人投资 · "+w.regions.get(region).name()+" "+kind.label,OwnerKind.PERSON,actor,amount));
        Stake s=new Stake(asset,actor,region,kind,w.date(),null,amount);w.stakes.put(asset,s);
        long journal=Finance.ventureCash(w,actor,Finance.Type.VENTURE_BUY,-amount);
        movement(w,s,MoveKind.BUY,amount,journal);
        if(actor==w.playerId())w.log(EventKind.INTEGRITY,actor,"购入 "+w.regions.get(region).name()+" "+kind.label+"私人投资。");
    }
    public static void sell(World w,long asset){sell(w,w.playerId(),asset);syncDuties(w);w.validate();}
    private static void sell(World w,long actor,long asset){
        Stake s=w.stakes.get(asset);if(s==null||s.owner()!=actor||s.closed()!=null)throw new IllegalArgumentException("无可出售的本人投资");
        long v=value(w,s);
        long journal=v==0?0:Finance.ventureCash(w,actor,Finance.Type.VENTURE_SELL,v);
        setValue(w,s,0);movement(w,s,MoveKind.SELL,v,journal);
        w.stakes.put(asset,new Stake(asset,actor,s.region(),s.kind(),s.opened(),w.date(),s.basis()));
        if(actor==w.playerId())w.log(EventKind.INTEGRITY,actor,"已退出地方私人投资，历史投资与交易记录保留。");
    }
    private static void setValue(World w,Stake s,long v){
        Asset a=w.assets.get(s.assetId());w.assets.put(a.id(),new Asset(a.id(),a.name(),a.ownerKind(),a.ownerId(),v));
    }
    private static void movement(World w,Stake s,MoveKind k,long amount,long journal){
        w.stakeMoves.add(new Move(w.allocate(),s.assetId(),w.date(),k,amount,journal));
    }
    static void month(World w){
        LocalDate month=w.date().minusMonths(1).withDayOfMonth(1);
        for(Stake s:new ArrayList<>(w.stakes.values()))if(s.closed()==null&&s.opened().isBefore(w.date())){
            long v=value(w,s);if(v==0)continue;
            int elapsed=(int)(w.date().toEpochDay()-Math.max(month.toEpochDay(),s.opened().toEpochDay()));
            Double g=Economy.growth(w,s.region(),false);
            Governance.State state=w.governance.get(s.region());
            Governance.Spend spent=Governance.lastSpend(w,s.region());
            int support=spent==null?0:(spent.spec().share(s.kind().category)-Governance.Preset.BALANCED.spec.share(s.kind().category))*3;
            int basisPoints=Math.max(-600,Math.min(600,(g==null?0:(int)(g*22))+(state.business()-6000)/25+support+
                new Random(w.seed()^s.assetId()*31^w.date().toEpochDay()).nextInt(401)-200));
            long change=v*basisPoints/10000*elapsed/month.lengthOfMonth();
            long income=Math.max(0,change/4),delta=change-income;
            if(delta!=0){setValue(w,s,v+delta);movement(w,s,MoveKind.VALUATION,delta,0);}
            if(income>0){long journal=Finance.ventureCash(w,s.owner(),Finance.Type.VENTURE_DIVIDEND,income);movement(w,s,MoveKind.DIVIDEND,income,journal);}
        }
    }
    private static List<Long> interests(World w,long person){
        List<Long> ids=new ArrayList<>();for(Stake s:householdStakes(w,person))ids.add(s.assetId());return ids;
    }
    private static void syncDuties(World w){
        if(w.governanceFocus!=0&&!Governance.canWork(w,w.playerId(),w.projects.get(w.governanceFocus)))w.governanceFocus=0;
        for(Person p:w.persons.values()){
            long id=p.id(),pos=Bureaucracy.currentPosition(w,id);Duty old=w.disclosureDuties.get(id);
            if(!w.rules.containsKey(pos)){
                if(old==null||old.due()==null&&openCase(w,id)==null)w.disclosureDuties.remove(id);
                continue;
            }
            List<Long> current=interests(w,id);long prior=old!=null&&old.positionId()==pos?old.declarationId():0;
            Declaration d=w.declarations.get(prior);LocalDate due=old==null?null:old.due();
            boolean changed=d==null?!current.isEmpty():!current.equals(d.stakes());
            if(changed&&due==null&&openCase(w,id)==null)due=w.date().plusDays(30);
            w.disclosureDuties.put(id,new Duty(id,pos,due,prior));
        }
    }
    public static Duty duty(World w,long id){return w.disclosureDuties.get(id);}
    public static Case openCase(World w,long id){
        for(Case c:w.integrityCases.values())if(c.subject()==id&&c.status()==CaseStatus.OPEN)return c;return null;
    }
    public static LocalDate promotionHold(World w,long id){
        LocalDate latest=null;for(Case c:w.integrityCases.values())if(c.subject()==id&&c.promotionBlockedUntil()!=null&&(latest==null||c.promotionBlockedUntil().isAfter(latest)))latest=c.promotionBlockedUntil();return latest;
    }
    public static String promotionBlock(World w,long id){
        LocalDate hold=promotionHold(w,id);return openCase(w,id)!=null?"申报调查尚未结束":hold!=null&&w.date().isBefore(hold)?"纪律处分限制任用至 "+hold:null;
    }
    public static void declare(World w){declare(w,w.playerId());syncDuties(w);w.validate();}
    private static void declare(World w,long id){
        Duty duty=w.disclosureDuties.get(id);if(duty==null)throw new IllegalArgumentException("仅在岗行政人员或存在未结申报义务者可以提交申报");
        Declaration last=w.declarations.get(duty.declarationId());
        if(duty.due()==null&&last!=null&&last.date().equals(w.date()))throw new IllegalArgumentException("今日已提交申报");
        long key=w.allocate(),family=w.persons.get(id).householdId();
        long householdWorth=Finance.netWorth(w,family);
        for(Person p:w.persons.values())if(p.householdId()==family)householdWorth=Math.addExact(householdWorth,Finance.netWorth(w,p.id()));
        w.declarations.put(key,new Declaration(key,id,duty.positionId(),w.date(),Finance.netWorth(w,id),householdWorth,interests(w,id)));
        w.disclosureDuties.put(id,new Duty(id,duty.positionId(),null,key));
        if(id==w.playerId())w.log(EventKind.INTEGRITY,id,"已提交个人及同住家庭利益申报。");
    }
    public static List<Long> conflicts(World w,long actor,long region,Governance.Category category){
        List<Long> ids=new ArrayList<>();
        if(Governance.jurisdiction(w,actor)==0||category==null)return ids;
        for(Stake s:householdStakes(w,actor))if(s.kind().category==category&&contains(w,region,s.region()))ids.add(s.assetId());
        return ids;
    }
    public static List<Long> projectConflicts(World w,long actor,Governance.Project p){
        return p==null?Collections.emptyList():conflicts(w,actor,p.target(),p.type().category);
    }
    public static List<Long> budgetConflicts(World w,long actor,long region,Governance.Spec spec){
        if(spec==null)return Collections.emptyList();
        Governance.Spec current=Governance.plan(w,region,w.date().withDayOfMonth(1));
        List<Long> list=new ArrayList<>();
        for(Governance.Category c:Governance.Category.values())if(spec.scale()*spec.share(c)>current.scale()*current.share(c))list.addAll(conflicts(w,actor,region,c));
        return list;
    }
    public static boolean familyConflict(World w,long a,long b){
        return a!=0&&b!=0&&a!=b&&w.persons.containsKey(a)&&w.persons.containsKey(b)&&(w.persons.get(a).householdId()==w.persons.get(b).householdId()||FamilyLife.closeKin(w,a,b));
    }
    public static Referral referral(World w,ReferralKind k,long ref){
        for(Referral r:w.referrals.values())if(r.kind()==k&&r.referenceId()==ref)return r;return null;
    }
    private static List<Long> referralInterests(World w,long actor,ReferralKind k,long ref){
        if(k==ReferralKind.PROJECT)return projectConflicts(w,actor,w.projects.get(ref));
        Governance.BudgetOrder o=w.budgetOrders.get(ref);return o==null?Collections.emptyList():budgetConflicts(w,actor,o.regionId(),o.spec());
    }
    private static long region(World w,ReferralKind k,long ref){
        if(k==ReferralKind.PROJECT){Governance.Project p=w.projects.get(ref);return p==null||p.status()!=Governance.ProjectStatus.PROPOSED?0:p.sponsor();}
        Governance.BudgetOrder b=w.budgetOrders.get(ref);return b==null||b.status()!=Governance.Decision.PENDING?0:b.regionId();
    }
    public static String recusalBlock(World w,long actor,ReferralKind k,long ref){
        long region=region(w,k,ref);
        if(region==0||!Governance.mayApprove(w,actor,region))return "仅本级正职可对待审事项申请回避";
        if(referral(w,k,ref)!=null)return "已移交独立审核";
        if(referralInterests(w,actor,k,ref).isEmpty())return "未发现本事项的直接利益关联";
        return null;
    }
    public static void recuse(World w,ReferralKind kind,long ref){recuse(w,w.playerId(),kind,ref);w.validate();}
    static void recuse(World w,long actor,ReferralKind k,long ref){
        String why=recusalBlock(w,actor,k,ref);if(why!=null)throw new IllegalArgumentException(why);
        long id=w.allocate(),region=region(w,k,ref);
        w.referrals.put(id,new Referral(id,k,ref,actor,region,w.date(),w.date().plusDays(7),null,ReferralStatus.PENDING,0,referralInterests(w,actor,k,ref),"直接利益关联，移交上级独立审核"));
        if(actor==w.playerId())w.log(EventKind.INTEGRITY,actor,"已申请 "+k.label+" 回避，原事项仍待审。");
    }
    public static long reviewer(World w,Referral r){
        long parent=w.regions.get(r.region()).parentId();long head=parent==0?0:Governance.chief(w,parent);
        return head!=0&&head!=r.actor()&&referralInterests(w,head,r.kind(),r.referenceId()).isEmpty()?head:0;
    }
    public static String reviewBlock(World w,long actor,Referral r){
        if(r==null||r.status()!=ReferralStatus.PENDING||w.date().isBefore(r.due()))return "尚不能进行独立审核";
        if(actor==0||reviewer(w,r)!=actor)return "无独立审核权限或存在利益关联";
        return null;
    }
    public static void review(World w,long id,boolean approve){
        Referral r=w.referrals.get(id);String why=reviewBlock(w,w.playerId(),r);if(why!=null)throw new IllegalArgumentException(why);
        finishReferral(w,r,w.playerId(),approve);w.validate();
    }
    private static void finishReferral(World w,Referral r,long reviewer,boolean approve){
        boolean accepted=Governance.resolveReferral(w,r,reviewer,approve);
        w.referrals.put(r.id(),new Referral(r.id(),r.kind(),r.referenceId(),r.actor(),r.region(),r.opened(),r.due(),w.date(),
            accepted?ReferralStatus.APPROVED:ReferralStatus.REJECTED,reviewer,r.interests(),accepted?"独立审核通过":"独立审核未通过或无合格审查人"));
        if(r.actor()==w.playerId()||reviewer==w.playerId())w.log(EventKind.INTEGRITY,r.actor(),"独立审核完成："+(accepted?"通过":"未通过")+"。");
    }
    static void positionChanged(World w){syncDuties(w);}
    static void endDay(World w){
        syncDuties(w);
        // Autonomous sample investments by private-sector households; no government cash is used.
        if(w.date().getDayOfMonth()==1&&(w.date().getMonthValue()-1)%3==0){
            for(Person p:w.persons.values()){
                long id=p.id();if(id==w.playerId()||Governance.jurisdiction(w,id)!=0||Finance.cash(w,id)<2_000_000||!stakes(w,id).isEmpty())continue;
                // Small independently sampled participation; public-office households handled by declaration if a family interest exists.
                if(new Random(w.seed()^id*31^w.date().toEpochDay()).nextInt(100)<6){
                    Region r=w.regions.get(p.regionId());if(r.kind().ordinal()<RegionKind.COUNTY.ordinal())continue;
                    VentureKind k=VentureKind.values()[(int)Math.floorMod(id,3)];
                    if(buyBlock(w,id,r.id(),k,200_000)==null)buy(w,id,r.id(),k,200_000);
                }
            }
            syncDuties(w);
        }
        for(Duty d:new ArrayList<>(w.disclosureDuties.values()))if(d.due()!=null){
            if(d.personId()!=w.playerId()){declare(w,d.personId());continue;}
            if(!w.date().isBefore(d.due())&&openCase(w,d.personId())==null){
                long id=w.allocate();List<Long> evidence=interests(w,d.personId());
                w.integrityCases.put(id,new Case(id,d.personId(),d.positionId(),w.date(),w.date().plusDays(14),d.due(),null,CaseStatus.OPEN,evidence,null,"利益申报义务到期未提交"));
                w.log(EventKind.INTEGRITY,d.personId(),"利益申报逾期，组织启动14日事实核查。");
            }
        }
        for(Case c:new ArrayList<>(w.integrityCases.values()))if(c.status()==CaseStatus.OPEN&&!w.date().isBefore(c.deadline())){
            Duty d=w.disclosureDuties.get(c.subject());boolean corrected=d!=null&&d.due()==null&&d.declarationId()!=0;
            int prior=0;for(Case other:w.integrityCases.values())if(other.subject()==c.subject()&&other.status()!=CaseStatus.OPEN)prior++;
            CaseStatus sanction=corrected&&prior==0?CaseStatus.WARNING:prior>=2?CaseStatus.DISMISSAL:CaseStatus.REPRIMAND;
            LocalDate hold=sanction==CaseStatus.WARNING?null:w.date().plusDays(sanction==CaseStatus.DISMISSAL?180:90);
            w.integrityCases.put(c.id(),new Case(c.id(),c.subject(),c.positionId(),c.opened(),c.deadline(),c.missedDue(),w.date(),sanction,c.evidence(),hold,
                corrected?"已完成补充申报，原逾期事实成立":"申报逾期事实成立，未完成补充申报"));
            if(sanction==CaseStatus.DISMISSAL)Bureaucracy.disciplineLeave(w,c.subject());
            if(d!=null&&d.due()!=null){
                if(Governance.jurisdiction(w,c.subject())!=0)w.disclosureDuties.put(c.subject(),new Duty(c.subject(),Bureaucracy.currentPosition(w,c.subject()),w.date().plusDays(30),d.declarationId()));
                else w.disclosureDuties.remove(c.subject()); // final sanction concludes former-post duty; case history remains
            }
            if(c.subject()==w.playerId())w.log(EventKind.INTEGRITY,c.subject(),"调查结束："+sanction.label+"。");
        }
        syncDuties(w);
        for(Referral r:new ArrayList<>(w.referrals.values()))if(r.status()==ReferralStatus.PENDING&&!w.date().isBefore(r.due())){
            long head=reviewer(w,r);
            if(head==w.playerId()&&w.date().isBefore(r.opened().plusDays(30)))continue;
            finishReferral(w,r,head==w.playerId()?0:head,head!=0&&head!=w.playerId());
        }
    }
    static void validate(World w,Set<Long> used){
        if(w.integrityStarted==null||w.integrityStarted.isAfter(w.date()))throw new IllegalStateException("监督模块日期缺失");
        Map<Long,Long> values=new HashMap<>();Set<Long> bought=new HashSet<>(),sold=new HashSet<>(),journalIds=new HashSet<>();
        Map<Long,Finance.Entry> finance=new HashMap<>();
        for(Finance.Entry e:w.journal)if(e.type()==Finance.Type.VENTURE_BUY||e.type()==Finance.Type.VENTURE_SELL||e.type()==Finance.Type.VENTURE_DIVIDEND)finance.put(e.id(),e);
        for(var item:w.stakes.entrySet()){
            Stake s=item.getValue();Asset a=w.assets.get(s.assetId());Region r=w.regions.get(s.region());
            if(item.getKey()!=s.assetId()||a==null||a.ownerKind()!=OwnerKind.PERSON||a.ownerId()!=s.owner()||!w.persons.containsKey(s.owner())||r==null||r.kind().ordinal()<RegionKind.COUNTY.ordinal()||s.kind()==null||!date(w,s.opened())||s.closed()!=null&&(!date(w,s.closed())||s.closed().isBefore(s.opened()))||s.basis()<100_000||s.basis()>5_000_000||
                w.accounts.values().stream().anyMatch(x->x.cashAssetId()==s.assetId()||x.fundAssetId()==s.assetId()))throw new IllegalStateException("私人投资无效");
            values.put(s.assetId(),0L);
        }
        LocalDate prev=w.integrityStarted;
        for(Move m:w.stakeMoves){
            Stake s=w.stakes.get(m.stakeId());if(m.id()<=0||!used.add(m.id())||s==null||m.kind()==null||!date(w,m.date())||m.date().isBefore(prev)||m.date().isBefore(s.opened())||sold.contains(s.assetId()))throw new IllegalStateException("私人投资交易无效");
            prev=m.date();long v=values.get(s.assetId()),expected=0;Finance.Type type=null;
            switch(m.kind()){
                case BUY->{if(!bought.add(s.assetId())||m.amount()!=s.basis()||!m.date().equals(s.opened()))throw new IllegalStateException("私人投资购入不符");v=m.amount();expected=-m.amount();type=Finance.Type.VENTURE_BUY;}
                case VALUATION->{if(!bought.contains(s.assetId())||m.amount()==0)throw new IllegalStateException("私人投资估值错误");v=Math.addExact(v,m.amount());}
                case DIVIDEND->{if(!bought.contains(s.assetId())||m.amount()<=0)throw new IllegalStateException("分红错误");expected=m.amount();type=Finance.Type.VENTURE_DIVIDEND;}
                case SELL->{if(!bought.contains(s.assetId())||!sold.add(s.assetId())||m.amount()!=v||!m.date().equals(s.closed()))throw new IllegalStateException("私人投资出售错误");v=0;expected=m.amount();type=Finance.Type.VENTURE_SELL;}
            }
            if(v<0)throw new IllegalStateException("私人投资余额为负");values.put(s.assetId(),v);
            if(expected==0){if(m.journalId()!=0)throw new IllegalStateException("无现金交易不得生成现金流水");}
            else{Finance.Entry e=finance.get(m.journalId());if(e==null||!journalIds.add(e.id())||e.type()!=type||e.ownerId()!=s.owner()||e.cashDelta()!=expected||!e.date().equals(m.date()))throw new IllegalStateException("私人投资与现金流水不符");}
        }
        if(!journalIds.equals(finance.keySet()))throw new IllegalStateException("私人投资现金流水缺失对应交易");
        for(Stake s:w.stakes.values())if(!bought.contains(s.assetId())||sold.contains(s.assetId())!=(s.closed()!=null)||values.get(s.assetId())!=value(w,s))throw new IllegalStateException("私人投资期末不平");
        Set<Long> officials=new HashSet<>();for(Person p:w.persons.values())if(Governance.jurisdiction(w,p.id())!=0)officials.add(p.id());
        if(!w.disclosureDuties.keySet().containsAll(officials))throw new IllegalStateException("公职申报义务不完整");
        for(var e:w.disclosureDuties.entrySet()){
            Duty d=e.getValue();Declaration last=w.declarations.get(d.declarationId());
            if(e.getKey()!=d.personId()||!w.persons.containsKey(d.personId())||!w.rules.containsKey(d.positionId())||
                officials.contains(d.personId())&&Bureaucracy.currentPosition(w,d.personId())!=d.positionId()||
                !officials.contains(d.personId())&&d.due()==null&&openCase(w,d.personId())==null||d.due()!=null&&d.due().isBefore(w.integrityStarted)||
                d.declarationId()!=0&&(last==null||last.personId()!=d.personId()||last.positionId()!=d.positionId()))throw new IllegalStateException("申报义务错误");
            List<Long> current=interests(w,d.personId());
            if(officials.contains(d.personId())&&d.due()==null&&openCase(w,d.personId())==null&&(last==null?!current.isEmpty():!current.equals(last.stakes())))throw new IllegalStateException("未申报利益缺少履行期限");
        }
        for(var e:w.declarations.entrySet()){
            Declaration d=e.getValue();if(d.id()<=0||e.getKey()!=d.id()||!used.add(d.id())||!w.persons.containsKey(d.personId())||!w.rules.containsKey(d.positionId())||!date(w,d.date()))throw new IllegalStateException("利益申报错误");
            verifyInterests(w,d.personId(),d.stakes(),d.date());
            for(long sid:d.stakes()){Stake stake=w.stakes.get(sid);if(stake.opened().isAfter(d.date())||stake.closed()!=null&&stake.closed().isBefore(d.date()))throw new IllegalStateException("申报日期与投资不符");}
        }
        Set<Long> pending=new HashSet<>();
        for(var e:w.integrityCases.entrySet()){
            Case c=e.getValue();if(c.id()<=0||e.getKey()!=c.id()||!used.add(c.id())||!w.persons.containsKey(c.subject())||!w.rules.containsKey(c.positionId())||!date(w,c.opened())||c.missedDue()==null||c.missedDue().isAfter(c.opened())||
                !c.opened().plusDays(14).equals(c.deadline())||c.status()==null||
                c.status()==CaseStatus.OPEN&&(c.closed()!=null||c.promotionBlockedUntil()!=null||!pending.add(c.subject())||!w.date().isBefore(c.deadline()))||
                c.status()!=CaseStatus.OPEN&&(!date(w,c.closed())||c.closed().isBefore(c.deadline()))||
                (c.status()==CaseStatus.REPRIMAND||c.status()==CaseStatus.DISMISSAL)!=(c.promotionBlockedUntil()!=null))throw new IllegalStateException("监督案件无效");
            verifyInterests(w,c.subject(),c.evidence(),c.opened());
        }
        Set<String> refs=new HashSet<>();
        for(var e:w.referrals.entrySet()){
            Referral r=e.getValue();
            if(r.id()<=0||e.getKey()!=r.id()||!used.add(r.id())||!w.persons.containsKey(r.actor())||!w.regions.containsKey(r.region())||r.kind()==null||r.status()==null||!date(w,r.opened())||!r.opened().plusDays(7).equals(r.due())||!refs.add(r.kind()+":"+r.referenceId())||r.interests().isEmpty()||
                r.status()==ReferralStatus.PENDING&&(r.closed()!=null||r.reviewer()!=0||region(w,r.kind(),r.referenceId())!=r.region())||
                r.status()!=ReferralStatus.PENDING&&(!date(w,r.closed())||r.closed().isBefore(r.due())||r.reviewer()!=0&&!w.persons.containsKey(r.reviewer()))||r.status()==ReferralStatus.APPROVED&&(r.reviewer()==0||r.reviewer()==r.actor()))throw new IllegalStateException("回避审核错误");
            verifyInterests(w,r.actor(),r.interests(),r.opened());
            if(r.kind()==ReferralKind.BUDGET){Governance.BudgetOrder b=w.budgetOrders.get(r.referenceId());if(b==null||b.regionId()!=r.region()||r.status()==ReferralStatus.APPROVED&&(b.status()!=Governance.Decision.APPROVED||b.decidedBy()!=r.reviewer()))throw new IllegalStateException("预算回避引用错误");}
            else{Governance.Project p=w.projects.get(r.referenceId());if(p==null||p.sponsor()!=r.region()||r.status()==ReferralStatus.APPROVED&&(p.decidedBy()!=r.reviewer()||p.status()==Governance.ProjectStatus.REJECTED||p.status()==Governance.ProjectStatus.PROPOSED))throw new IllegalStateException("项目回避引用错误");}
        }
    }
    private static boolean date(World w,LocalDate d){return d!=null&&!d.isBefore(w.integrityStarted)&&!d.isAfter(w.date());}
    private static void verifyInterests(World w,long person,List<Long> ids,LocalDate date){
        Set<Long> unique=new HashSet<>();for(long id:ids){Stake s=w.stakes.get(id);if(s==null||!unique.add(id)||!FamilyLife.cohabitedOn(w,s.owner(),person,date))throw new IllegalStateException("家庭利益引用错误");}
    }
}
