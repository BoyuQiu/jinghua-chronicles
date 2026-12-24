package game.jinghua.core;
import java.nio.file.*;
import java.io.*;
import java.time.*;
import java.util.*;
import static game.jinghua.core.World.*;

public final class WorldTest {
    private static int checks=0;
    private static void check(boolean b,String label){if(!b)throw new AssertionError(label);checks++;System.out.println("PASS "+label);}
    public static void main(String[] args)throws Exception{
        World w=Scenario.create(20250101,"沈明","男",24);
        check(w.regions().values().stream().anyMatch(r->r.kind()==RegionKind.COUNTRY&&r.name().equals("津兰共和国")),"renamed republic");
        check(w.profiles().size()==101&&PersonLife.household(w,w.playerId()).size()==2&&w.profile(w.playerId()).education()==PersonLife.Education.BACHELOR,"profiles and parents");
        check(w.persons().size()==101,"100 NPC + player");
        check(w.regions().size()==22,"1 country, 1 province, 2 cities, 6 counties, 12 towns");
        check(w.organizations().size()==35 && w.positions().size()==92,"35 organizations, 92 posts including government deputies");
        check(w.households().size()==50 && w.relationships().size()==112,"households and directed relationships");
        check(w.player().age(w.date())==24 && w.personalAssets(w.playerId())==1200000,"custom character");
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(Scenario.create(20250101,"沈明","男",24))),"seed reproducibility");
        check(!Arrays.equals(SaveStore.encode(w),SaveStore.encode(Scenario.create(99,"沈明","男",24))),"different seed");
        Engine e=new Engine(w);EnumMap<Engine.Phase,Integer> fired=new EnumMap<>(Engine.Phase.class);
        e.register((world,phase)->fired.merge(phase,1,Integer::sum));
        e.advance(365);
        check(w.date().equals(LocalDate.of(2026,1,1)) && w.player().age(w.date())==25,"calendar and aging");
        check(fired.get(Engine.Phase.DAILY)==365&&fired.get(Engine.Phase.WEEKLY)==52&&fired.get(Engine.Phase.MONTHLY)==12&&fired.get(Engine.Phase.QUARTERLY)==4&&fired.get(Engine.Phase.YEARLY)==1,"scheduler boundaries");
        byte[] bytes=SaveStore.encode(w);
        World restored=SaveStore.decode(bytes);
        check(Arrays.equals(bytes,SaveStore.encode(restored)),"lossless snapshot round trip");
        new Engine(w).advance(3652);new Engine(restored).advance(3652);
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(restored)),"10 year continuation identical");
        check(w.date().equals(LocalDate.of(2036,1,1)) && w.player().age(w.date())==35,"10-year long simulation");
        Path tmp=Files.createTempDirectory("jinghua-test");
        SaveStore s=new SaveStore(tmp);
        s.save("slot1",w);s.save("slot2",restored);s.save("auto",Scenario.create(4,"周宁","女",29));
        check(Arrays.equals(SaveStore.encode(s.load("slot1")),SaveStore.encode(w)) && s.load("auto").player().name().equals("周宁") && s.exists("slot2") && !s.exists("slot3"),"separate save slots");
        s.save("slot1",s.load("auto"));
        check(s.load("slot1").player().name().equals("周宁"),"overwrite save");
        advanceSaveTests(s, tmp);
        byte[] corrupt=bytes.clone();corrupt[corrupt.length-1]^=42;
        boolean rejected=false;try{SaveStore.decode(corrupt);}catch(IOException expected){rejected=true;}
        check(rejected,"corruption rejected");
        byte[] version=bytes.clone();version[7]=99;rejected=false;try{SaveStore.decode(version);}catch(IOException expected){rejected=true;}
        check(rejected,"unknown schema rejected without overwrite");
        rejected=false;try{s.slotPath("../evil");}catch(IllegalArgumentException expected){rejected=true;}check(rejected,"slot traversal rejected");
        World broken=Scenario.create(1,"沈明","男",24);Position p=broken.positions.values().iterator().next();broken.positions.put(p.id(),new Position(p.id(),p.name(),-99,0));
        rejected=false;try{broken.validate();}catch(IllegalStateException expected){rejected=true;}check(rejected,"dangling reference rejected");
        try (DirectoryStream<Path> files = Files.newDirectoryStream(tmp)) {
            for (Path f : files) Files.delete(f);
        }
        Files.delete(tmp);
        personalTests();
        financeTests();
        householdPaymentTests();
        bureaucracyTests();
        economyTests();
        governanceTests();
        politicsTests();
        integrityTests();
        familyTests();
        guideTests();
        balanceTests();
        System.out.println("TOTAL "+checks+" checks passed. Events after 11 years: "+w.events().size());
    }
    private static void advanceSaveTests(SaveStore first, Path directory) throws IOException {
        SaveStore reopened = new SaveStore(directory.resolve("."));
        World old = first.load("auto");
        World replacement = Scenario.create(9, "李明", "男", 25);
        try (SaveStore.Advance retired = first.beginAdvance()) {
            new Engine(old).advance(7);
            check(reopened.openAuto().date().equals(Scenario.START) && retired.cancelled(),
                "reopening reads the last committed checkpoint and cancels the previous advance");
            reopened.save("auto", replacement);
            check(!retired.saveCheckpoint(old) && reopened.load("auto").seed() == replacement.seed(),
                "a late checkpoint cannot overwrite a replacement world");
        }
        try (SaveStore.Advance pending = first.beginAdvance()) {
            reopened.save("auto", replacement);
            check(pending.cancelled() && !pending.saveCheckpoint(old),
                "a foreground autosave invalidates an older background advance");
        }
        try (SaveStore.Advance paused = reopened.beginAdvance()) {
            paused.cancel();
            check(paused.saveCheckpoint(old) && first.load("auto").date().equals(old.date()),
                "a paused advance still saves its completed day when the session is current");
        }
    }

    private static void householdPaymentTests() throws IOException {
        World w=Scenario.create(491,"共担测试","女",25);
        long player=w.playerId(), home=w.player().householdId();
        Finance.Account a=w.accounts.get(home);
        w.accounts.put(home,new Finance.Account(home,a.cashAssetId(),a.fundAssetId(),a.openingCash(),
            a.loan(),a.arrears(),a.budget(),0,50_000_000,31));
        Finance.settleHousehold(w,home);
        long debt=w.accounts.get(home).arrears(), personal=Finance.cash(w,player), houseCash=Finance.cash(w,home);
        long personalDebt=Finance.liabilities(w,player);
        byte[] before=SaveStore.encode(w);
        boolean rejected=false;
        try{Finance.payHouseholdArrears(w,personal+1);}catch(IllegalArgumentException expected){rejected=true;}
        check(rejected&&Arrays.equals(before,SaveStore.encode(w)),"household payment rejects insufficient cash without changing the world");
        var date=w.date();
        Finance.payHouseholdArrears(w,10_000);
        check(w.accounts.get(home).arrears()==debt-10_000&&Finance.cash(w,player)==personal-10_000&&
              Finance.cash(w,home)==houseCash&&Finance.liabilities(w,player)==personalDebt&&w.date().equals(date),
              "household arrears decrease immediately without moving time or changing personal debt");
        check(Finance.entries(w,home,2).stream().map(Finance.Entry::type).toList().equals(List.of(Finance.Type.REPAY,Finance.Type.CONTRIBUTION))&&
              SaveStore.decode(SaveStore.encode(w)).accounts().get(home).arrears()==debt-10_000,
              "household payment keeps both journal entries and survives save/load");
    }

    private static void personalTests() throws Exception {
        World w=Scenario.create(18,"程远","男",24);long id=w.playerId();
        PersonLife.Profile p=w.profile(id);Engine e=new Engine(w);
        long target=PersonLife.socialTargets(w,id).stream().filter(q->q.householdId()!=w.player().householdId()).findFirst().get().id();
        Map<Long,PersonLife.Profile> old=new HashMap<>(w.profiles());
        e.act(PersonLife.Action.STUDY,0);
        check(w.date().equals(Scenario.START.plusDays(1)) && w.profile(id).studyDays()==1 && w.profile(id).energy()<p.energy(),"one action consumes one day and energy");
        check(w.profiles().entrySet().stream().anyMatch(x->x.getKey()!=id&&!x.getValue().equals(old.get(x.getKey()))),"NPC automatic daily action");
        int energy=w.profile(id).energy();e.act(PersonLife.Action.REST,0);
        check(w.profile(id).energy()>energy,"rest restores energy");
        int before=w.relationships().values().stream().filter(r->r.fromId()==id&&r.toId()==target).mapToInt(Relationship::interactions).findFirst().orElse(0);
        e.act(PersonLife.Action.SOCIALIZE,target);
        check(w.relationships().values().stream().anyMatch(r->r.fromId()==id&&r.toId()==target&&r.interactions()>before),"targeted social interaction");
        check(w.relationships().values().stream().anyMatch(r->r.fromId()==target&&r.toId()==id),"reciprocal directional relation");
        e.act(PersonLife.Action.FAMILY,0);
        check(w.profile(id).familyDays()==1 && w.relationships().values().stream().anyMatch(r->r.fromId()==id&&r.kind().equals("父亲")&&r.interactions()>0),"family activity and kinship preserved");
        byte[] snapshot=SaveStore.encode(w);boolean rejected=false;
        try{e.act(PersonLife.Action.SOCIALIZE,id);}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected&&Arrays.equals(snapshot,SaveStore.encode(w)),"invalid action has no side effects");
        World noParents=Scenario.create(18,"程远","女",22,new PersonLife.Setup(PersonLife.Education.VOCATIONAL,PersonLife.Background.RURAL,PersonLife.Trait.REFLECTIVE,PersonLife.Occupation.JOBSEEKER,false));
        check(PersonLife.household(noParents,noParents.playerId()).isEmpty() && PersonLife.blocked(noParents,noParents.playerId(),PersonLife.Action.FAMILY,0)!=null && PersonLife.blocked(noParents,noParents.playerId(),PersonLife.Action.WORK,0)!=null,"custom setup, action constraints");
        rejected=false;try{Scenario.create(1,"林","男",18,new PersonLife.Setup(PersonLife.Education.DOCTOR,PersonLife.Background.WORKER,PersonLife.Trait.STEADY,PersonLife.Occupation.OFFICE,false));}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"education age validation");
        int knowledge=w.profile(id).knowledge();
        for(int i=0;i<40;i++)new Engine(w).act(i%2==0?PersonLife.Action.STUDY:PersonLife.Action.REST,0);
        check(w.profile(id).knowledge()>knowledge,"practice grows skills");
        try(InputStream in=WorldTest.class.getResourceAsStream("/v1-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v1 fixture");
            World legacy=SaveStore.decode(in.readAllBytes());
            check(legacy.date().equals(Scenario.START.plusDays(45)) && legacy.player().name().equals("沈明") && legacy.persons().size()==101 && legacy.households().size()==51 && legacy.relationships().size()==108 && legacy.personalAssets(legacy.playerId())==1200000,"real V1 migration preserves world");
            check(legacy.regions().values().stream().anyMatch(r->r.name().equals("津兰共和国")) && legacy.profiles().size()==101,"migration renames country and fills profiles");
            check(Arrays.equals(SaveStore.encode(legacy),SaveStore.encode(SaveStore.decode(SaveStore.encode(legacy)))),"migrated current schema roundtrip");
        }
    }
    private static void financeTests() throws Exception {
        World w=Scenario.create(123,"津兰测试","男",25);
        long id=w.playerId(),house=w.player().householdId();
        check(w.accounts().size()==w.persons().size()+w.households().size()&&Finance.cash(w,id)==1200000&&Finance.cash(w,house)==800000,"separate financial accounts retain opening cash");
        long total=Finance.netWorth(w,id)+Finance.netWorth(w,house);
        Finance.contribute(w,100000);
        check(Finance.cash(w,id)==1100000&&Finance.cash(w,house)==900000&&Finance.netWorth(w,id)+Finance.netWorth(w,house)==total,"family contribution conserves assets");
        long worth=Finance.netWorth(w,id);Finance.buy(w,200000);
        check(Finance.fund(w,id)==200000&&Finance.cash(w,id)==900000&&Finance.netWorth(w,id)==worth,"investment purchase does not double count");
        Finance.sell(w,50000);
        check(Finance.fund(w,id)==150000&&Finance.cash(w,id)==950000&&Finance.netWorth(w,id)==worth,"fund redemption preserves net worth");
        Finance.borrow(w,100000);
        check(Finance.cash(w,id)==1050000&&Finance.liabilities(w,id)==100000&&Finance.netWorth(w,id)==worth,"borrowing adds equal liability");
        Finance.repay(w,40000);
        check(Finance.liabilities(w,id)==60000&&Finance.cash(w,id)==1010000&&Finance.netWorth(w,id)==worth,"loan repayment preserves net worth");
        byte[] snap=SaveStore.encode(w);boolean rejected=false;
        try{Finance.buy(w,99999999);}catch(IllegalArgumentException e){rejected=true;}
        check(rejected&&Arrays.equals(snap,SaveStore.encode(w)),"unaffordable transfer has no side effects");
        rejected=false;try{Finance.borrow(w,Finance.borrowingLimit(w,id)+1);}catch(IllegalArgumentException e){rejected=true;}
        check(rejected&&Arrays.equals(snap,SaveStore.encode(w)),"loan ceiling has no side effects");
        Engine engine=new Engine(w);Finance.budget(w,Finance.Budget.FRUGAL);
        engine.act(PersonLife.Action.WORK,0);
        long wage=w.accounts().get(id).accruedIncome();
        check(wage>0&&w.accounts().get(id).accruedCost()==Finance.Budget.FRUGAL.dailyCost&&w.accounts().get(id).accrualDays()==1,"daily accrual follows occupation and budget");
        engine.act(PersonLife.Action.REST,0);
        check(w.accounts().get(id).accruedIncome()==wage&&Finance.cash(w,id)==1010000,"rest does not earn wages, cash not paid early");
        for(int i=0;i<29;i++)engine.act(PersonLife.Action.REST,0);
        check(w.date().equals(LocalDate.of(2025,2,1))&&w.accounts().get(id).accrualDays()==0&&w.accounts().get(id).accruedIncome()==0&&w.accounts().get(id).accruedCost()==0,"month rollover clears accrual exactly once");
        check(w.journal().stream().anyMatch(e->e.ownerId()==id&&e.type()==Finance.Type.INCOME&&e.cashDelta()==wage),"pay actual accrued wage");
        check(w.journal().stream().anyMatch(e->e.ownerId()==id&&e.type()==Finance.Type.PERSONAL_COST&&-e.cashDelta()+e.arrearsDelta()==31*Finance.Budget.FRUGAL.dailyCost),"month living expense exactly 31 days");
        check(w.journal().stream().anyMatch(e->e.ownerId()==id&&e.type()==Finance.Type.INTEREST&&e.loanDelta()==300)&&Finance.liabilities(w,id)<60000,"monthly loan interest and installment");
        check(w.journal().stream().anyMatch(e->e.ownerId()==house&&e.type()==Finance.Type.HOUSEHOLD_COST&&-e.cashDelta()+e.arrearsDelta()==31*9000L),"shared costs paid once per household");
        check(w.journal().stream().anyMatch(e->e.ownerId()!=id&&e.type()==Finance.Type.PERSONAL_COST),"NPC finances settle autonomously");
        check(w.journal().stream().anyMatch(e->e.ownerId()!=id&&e.type()==Finance.Type.BUY),"NPCs invest surplus cash independently");
        check(w.journal().stream().anyMatch(e->e.ownerId()==id&&e.type()==Finance.Type.RETURN&&Math.abs(e.fundDelta())<=4500),"seeded monthly investment valuation");
        World frugal=Scenario.create(32,"预算测试","女",24),comfort=Scenario.create(32,"预算测试","女",24);
        Finance.budget(frugal,Finance.Budget.FRUGAL);Finance.budget(comfort,Finance.Budget.COMFORT);
        new Engine(frugal).act(PersonLife.Action.REST,0);new Engine(comfort).act(PersonLife.Action.REST,0);
        check(comfort.profile(comfort.playerId()).mood()>frugal.profile(frugal.playerId()).mood()&&comfort.accounts().get(comfort.playerId()).accruedCost()>frugal.accounts().get(frugal.playerId()).accruedCost(),"budget trades cost for wellbeing");
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(SaveStore.decode(SaveStore.encode(w)))),"financial state roundtrip");
        World poor=Scenario.create(12,"待业测试","男",24,new PersonLife.Setup(PersonLife.Education.BACHELOR,PersonLife.Background.WORKER,PersonLife.Trait.PRAGMATIC,PersonLife.Occupation.JOBSEEKER,false));
        long p=poor.playerId();Finance.buy(poor,Finance.cash(poor,p));Finance.budget(poor,Finance.Budget.COMFORT);
        new Engine(poor).advance(31);
        check(Finance.cash(poor,p)==0&&poor.accounts().get(p).arrears()==31*Finance.Budget.COMFORT.dailyCost&&Finance.borrowingLimit(poor,p)==0,"unpaid bills become arrears, cash never negative");
        Finance.sell(poor,300000);long debt=Finance.liabilities(poor,p);Finance.repay(poor,debt);
        check(Finance.liabilities(poor,p)==0&&Finance.cash(poor,p)==300000-debt,"repayment prioritizes arrears");
        // Ledger tamper is rejected even when the modified asset still has a positive balance.
        Asset asset=w.assets.get(w.accounts().get(id).cashAssetId());
        w.assets.put(asset.id(),new Asset(asset.id(),asset.name(),asset.ownerKind(),asset.ownerId(),asset.cents()+1));
        rejected=false;try{w.validate();}catch(IllegalStateException e){rejected=true;}
        check(rejected,"ledger reconciliation detects balance tampering");
        try(InputStream in=WorldTest.class.getResourceAsStream("/v2-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v2 fixture");
            World legacy=SaveStore.decode(in.readAllBytes());
            check(legacy.date().equals(Scenario.START.plusDays(45))&&legacy.profile(legacy.playerId()).studyDays()>0&&Finance.cash(legacy,legacy.playerId())==1200000&&legacy.journal().isEmpty()&&legacy.accounts().get(legacy.playerId()).accrualDays()==0,
                "real V2 migration preserves progress and starts clean ledger");
        }
    }
    private static void bureaucracyTests() throws Exception {
        World w=Scenario.create(123,"人事测试","男",25);long id=w.playerId();
        check(w.rules().size()==66 && w.cadres().size()==101 && Bureaucracy.identity(w,id)==Bureaucracy.Identity.CIVILIAN,"government rule coverage and separate identities");
        check(Bureaucracy.permissions(w,id).isEmpty(),"civilian has no official permission");
        Bureaucracy.Opening entry=Bureaucracy.activeOpenings(w).stream().filter(o->Bureaucracy.eligibility(w,id,o)==null).findFirst().orElseThrow();
        check(w.rules().get(entry.positionId()).requiredRank()==Bureaucracy.Rank.CLERK,"entry positions only");
        Bureaucracy.Opening high=Bureaucracy.activeOpenings(w).stream().filter(o->w.rules().get(o.positionId()).requiredRank().ordinal()>1).findFirst().orElseThrow();
        byte[] before=SaveStore.encode(w);boolean rejected=false;
        try{Bureaucracy.apply(w,high.id());}catch(IllegalArgumentException e){rejected=true;}
        check(rejected&&Arrays.equals(before,SaveStore.encode(w)),"civilian cannot skip ranks");
        rejected=false;try{Bureaucracy.recommend(w,entry.id(),w.persons().keySet().stream().filter(x->x!=id).findFirst().get());}catch(IllegalArgumentException e){rejected=true;}
        check(rejected&&Arrays.equals(before,SaveStore.encode(w)),"unauthorized nomination rejected");
        Bureaucracy.apply(w,entry.id());check(Bureaucracy.pending(w)!=null&&w.positions().get(entry.positionId()).occupantId()==0,"application does not self appoint");
        rejected=false;try{Bureaucracy.apply(w,entry.id());}catch(IllegalArgumentException e){rejected=true;}
        check(rejected,"one application at a time");
        World pending=SaveStore.decode(SaveStore.encode(w));check(Bureaucracy.pending(pending)!=null,"pending application persisted");
        new Engine(w).advance(30);new Engine(pending).advance(30);
        check(Bureaucracy.pending(w)==null&&Arrays.equals(SaveStore.encode(w),SaveStore.encode(pending)),"selection at deadline deterministic after reload");
        Bureaucracy.Application result=w.applications().values().iterator().next();
        Bureaucracy.Opening decided=w.openings().get(entry.id());
        check(result.decided()!=null&&result.score()>=0&&decided.status()!=Bureaucracy.OpeningStatus.OPEN&&decided.candidateCount()>0,"record score and decision");
        check(w.openings().values().stream().anyMatch(o->o.winnerId()!=0&&o.winnerId()!=id),"NPCs apply and compete autonomously");
        // Controlled high-merit fixture ensures appointment, task progress and resignation can be verified,
        // rather than relying on a seed to happen to grant the player a position.
        World strong=Scenario.create(77,"考核测试","女",28,new PersonLife.Setup(PersonLife.Education.DOCTOR,PersonLife.Background.PROFESSIONAL,PersonLife.Trait.DILIGENT,PersonLife.Occupation.OFFICE,false));
        long pid=strong.playerId();PersonLife.Profile p=strong.profile(pid);
        strong.profiles.put(pid,new PersonLife.Profile(p.education(),p.background(),p.trait(),p.occupation(),100,100,100,100,100,p.health(),100,0,p.mood(),0,0,0,0,0,p.lastAction(),p.career()));
        long privateWage=Finance.dailyWage(strong,pid);
        Bureaucracy.Opening wanted=Bureaucracy.activeOpenings(strong).stream().filter(o->Bureaucracy.eligibility(strong,pid,o)==null).findFirst().orElseThrow();
        Bureaucracy.apply(strong,wanted.id());
        new Engine(strong).advance(30);
        check(Bureaucracy.currentPosition(strong,pid)==wanted.positionId()&&Bureaucracy.identity(strong,pid)==Bureaucracy.Identity.CIVIL_SERVICE&&strong.cadres().get(pid).grade()==Bureaucracy.Rank.CLERK,"competitive appointment joins service and updates grade");
        check(Finance.dailyWage(strong,pid)>privateWage&&strong.profile(pid).career().size()==2,"appointment updates wage and career");
        check(Bureaucracy.permissions(strong,pid).contains(Bureaucracy.Permission.REPORT)&&!Bureaucracy.permissions(strong,pid).contains(Bureaucracy.Permission.RECOMMEND),"clerk permissions restricted");
        long post=wanted.positionId();int progress=strong.tasks().get(post).progress();Engine e=new Engine(strong);
        if(PersonLife.blocked(strong,pid,PersonLife.Action.WORK,0)!=null)e.act(PersonLife.Action.REST,0);
        e.act(PersonLife.Action.WORK,0);
        // If the day crossed month-end the old task is archived; work must still be recorded.
        check(strong.tasks().get(post).progress()>progress||strong.taskHistory().stream().anyMatch(t->t.positionId()==post&&t.assignee()==pid&&t.progress()>progress),"work advances actual assigned task");
        check(Bureaucracy.activeOpenings(strong).stream().filter(o->strong.rules().get(o.positionId()).requiredRank()==Bureaucracy.Rank.SECTION_DEPUTY).allMatch(o->Bureaucracy.eligibility(strong,pid,o)!=null),"minimum tenure blocks immediate promotion");
        boolean submittedPromotion=false;
        for(int i=0;i<180&&strong.cadres().get(pid).grade()==Bureaucracy.Rank.CLERK;i++){
            if(Bureaucracy.pending(strong)==null){
                Bureaucracy.Opening next=Bureaucracy.activeOpenings(strong).stream().filter(o->Bureaucracy.eligibility(strong,pid,o)==null&&strong.rules().get(o.positionId()).requiredRank().ordinal()>strong.cadres().get(pid).grade().ordinal()).findFirst().orElse(null);
                if(next!=null){Bureaucracy.apply(strong,next.id());submittedPromotion=true;}
            }
            e.act(i%2==0&&PersonLife.blocked(strong,pid,PersonLife.Action.WORK,0)==null?PersonLife.Action.WORK:PersonLife.Action.REST,0);
        }
        check(submittedPromotion&&strong.cadres().get(pid).grade()==Bureaucracy.Rank.SECTION_DEPUTY&&strong.cadres().get(pid).serviceDays()>=90,"real one-grade promotion through second competition");
        long promoted=Bureaucracy.currentPosition(strong,pid);
        check(strong.profile(pid).career().size()==3&&strong.positions().get(post).occupantId()!=pid&&strong.positions().get(promoted).occupantId()==pid,"promotion transfers actual post and preserves history");
        long org=strong.positions().get(promoted).organizationId();
        long staff=strong.positions().values().stream().filter(x->x.organizationId()==org&&strong.rules().get(x.id()).role()==Bureaucracy.Role.STAFF).findFirst().get().id();
        long unrelated=strong.rules().values().stream().filter(x->x.role()==Bureaucracy.Role.STAFF&&strong.positions().get(x.positionId()).organizationId()!=org).findFirst().get().positionId();
        check(Bureaucracy.canReview(strong,pid,staff)&&!Bureaucracy.canReview(strong,pid,unrelated)&&Bureaucracy.permissions(strong,pid).contains(Bureaucracy.Permission.RECOMMEND),"deputy authority limited to own subordinate posts");
        check(strong.relationships().values().stream().anyMatch(r->r.fromId()==pid&&r.kind().equals("工作关系")&&r.interactions()>0),"working develops professional relations");
        World retirement=SaveStore.decode(SaveStore.encode(strong));Person retiree=retirement.player();
        retirement.persons.put(pid,new Person(pid,retiree.name(),retiree.gender(),retirement.date().minusYears(65).plusDays(1),retiree.regionId(),retiree.householdId()));
        new Engine(retirement).advance(1);
        check(Bureaucracy.identity(retirement,pid)==Bureaucracy.Identity.RETIRED&&Bureaucracy.currentPosition(retirement,pid)==0&&retirement.cadres().get(pid).grade()==Bureaucracy.Rank.SECTION_DEPUTY&&Finance.dailyWage(retirement,pid)==10000,"retirement releases post and retains former grade");
        World dismissed=SaveStore.decode(SaveStore.encode(strong));Engine sleeping=new Engine(dismissed);
        for(int i=0;i<120&&Bureaucracy.currentPosition(dismissed,pid)!=0;i++)sleeping.act(PersonLife.Action.REST,0);
        check(Bureaucracy.currentPosition(dismissed,pid)==0&&dismissed.profile(pid).occupation()==PersonLife.Occupation.JOBSEEKER&&dismissed.events().stream().anyMatch(x->x.subjectId()==pid&&x.text().contains("考核不合格，组织免职")),"repeated underperformance removes incumbent");
        World nom=SaveStore.decode(SaveStore.encode(strong));
        Position subordinate=nom.positions().get(staff);
        if(subordinate.occupantId()!=0){
            Person old=nom.persons.get(subordinate.occupantId());
            nom.persons.put(old.id(),new Person(old.id(),old.name(),old.gender(),nom.date().minusYears(65).plusDays(1),old.regionId(),old.householdId()));
            new Engine(nom).advance(1);
        }
        Bureaucracy.Opening vacant=Bureaucracy.activeOpenings(nom).stream().filter(o->o.positionId()==staff).findFirst().orElseThrow();
        List<Person> candidates=Bureaucracy.recommendationCandidates(nom,vacant.id());
        check(!candidates.isEmpty(),"eligible candidates for subordinate vacancy");
        Bureaucracy.recommend(nom,vacant.id(),candidates.get(0).id());
        check(nom.openings().get(vacant.id()).recommendedId()==candidates.get(0).id()&&nom.positions().get(staff).occupantId()==0,"authorized recommendation does not directly appoint");
        Bureaucracy.resign(strong);
        check(Bureaucracy.currentPosition(strong,pid)==0&&strong.positions().get(promoted).occupantId()==0&&strong.profile(pid).occupation()==PersonLife.Occupation.JOBSEEKER&&strong.cadres().get(pid).grade()==Bureaucracy.Rank.NONE,"resignation clears post and updates labor income");
        check(Bureaucracy.activeOpenings(strong).stream().anyMatch(o->o.positionId()==promoted),"resigned post reopens");
        new Engine(strong).advance((int)(LocalDate.of(2026,1,1).toEpochDay()-strong.date().toEpochDay()));
        check(strong.reviews().stream().anyMatch(r->r.personId()==pid&&r.year()==2025&&r.score()>=85),"annual review retains completed service after resignation");
        World withdraw=Scenario.create(11,"撤回测试","男",24);
        long op=Bureaucracy.activeOpenings(withdraw).stream().filter(o->Bureaucracy.eligibility(withdraw,withdraw.playerId(),o)==null).findFirst().orElseThrow().id();
        Bureaucracy.apply(withdraw,op);Bureaucracy.withdraw(withdraw);
        check(Bureaucracy.pending(withdraw)==null&&withdraw.applications().values().iterator().next().status()==Bureaucracy.ApplicationStatus.WITHDRAWN,"withdrawal retains history");
        try(InputStream in=WorldTest.class.getResourceAsStream("/v3-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v3 fixture");
            World old=SaveStore.decode(in.readAllBytes());long person=old.playerId();
            check(old.date().equals(Scenario.START.plusDays(45))&&old.rules().size()==66&&old.positions().size()==92&&old.journal().size()>0&&Finance.fund(old,person)>0&&Finance.liabilities(old,person)>0,"real V3 migration preserves finance and adds bureaucratic structure");
            check(Arrays.equals(SaveStore.encode(old),SaveStore.encode(SaveStore.decode(SaveStore.encode(old)))),"schema 4 roundtrip");
        }
    }
    private static void economyTests()throws Exception {
        World w=Scenario.create(491,"宏观测试","男",24);long root=Economy.countryId(w),id=w.playerId(),home=w.player().regionId();
        Economy.Snapshot start=Economy.report(w,root);
        check(w.economicLeaves().size()==12&&w.producers().size()==78&&w.treasuries().size()==22&&w.macroHistory().isEmpty(),"12 independent local economies, 78 producers, 22 fiscal accounts");
        check(w.producers().values().stream().filter(p->p.organizationId()!=0).count()==6&&start.days()==0&&start.population()==2400000,"named enterprises included once, baseline not fake history");
        check(start.nominalGdp()>0&&start.publicGdp()>0&&start.publicGdp()<start.nominalGdp()&&start.unemployment()>0&&start.price()==10000,"baseline sector ownership and labor statistics");
        long oldCost=Economy.indexedCost(w,home,4800),oldNominal=Finance.dailyWage(w,id);
        Engine e=new Engine(w);e.advance(31);
        Economy.Snapshot january=Economy.report(w,root);
        check(january.month().equals(LocalDate.of(2025,1,1))&&january.days()==31&&w.macroHistory().size()==22&&w.firmHistory().size()==78&&w.fiscalHistory().size()==22,"complete monthly regional consolidation");
        long value=w.firmHistory().stream().mapToLong(Economy.FirmReport::valueAdded).sum();
        long real=w.firmHistory().stream().mapToLong(Economy.FirmReport::realValue).sum();
        long taxes=w.firmHistory().stream().mapToLong(f->f.businessTax()+f.payrollTax()).sum();
        long collected=w.fiscalHistory().stream().mapToLong(Economy.FiscalReport::tax).sum();
        check(january.nominalGdp()==value&&january.realGdp()==real&&january.nominalGdp()==january.agriculture()+january.industry()+january.services(),"GDP uses value added and sectors reconcile");
        check(taxes==collected&&january.tax()==taxes&&w.fiscalHistory().stream().mapToLong(Economy.FiscalReport::dividends).sum()==january.dividends(),"enterprise taxes and public dividends received exactly once");
        check(w.fiscalHistory().stream().mapToLong(Economy.FiscalReport::transferIn).sum()==w.fiscalHistory().stream().mapToLong(Economy.FiscalReport::transferOut).sum(),"fiscal transfers conserve public cash");
        Economy.FiscalSummary consolidated=Economy.consolidatedFiscal(w,root);
        check(consolidated.netTransfers()==0&&consolidated.tax()==taxes&&consolidated.balance()==w.fiscalHistory().stream().mapToLong(Economy.FiscalReport::balance).sum(),"consolidated fiscal excludes internal transfers");
        check(w.firmHistory().stream().allMatch(f->f.sales()-f.inputs()==f.valueAdded()&&f.closingCash()==f.openingCash()+f.valueAdded()-f.wages()-f.businessTax()-f.interest()-f.dividends()-f.investment()+f.borrowing()-f.repayment()),"enterprise funds reconcile");
        check(w.fiscalHistory().stream().allMatch(f->f.closingCash()==f.openingCash()+f.balance()+f.borrowing()-f.repayment()&&f.closingDebt()==f.openingDebt()+f.borrowing()-f.repayment()),"treasury cash and debt reconcile");
        check(Economy.report(w,home).population()==400000&&Economy.producers(w,home).size()==13&&Economy.consolidatedDebt(w,root)==w.treasuries().values().stream().mapToLong(Economy.Treasury::debt).sum(),"territorial reports and consolidated national debt");
        check(Economy.indexedCost(w,home,4800)==4800L*Economy.priceIndex(w,home)/10000&&Economy.indexedWage(w,home,oldNominal)==oldNominal*Economy.wageIndex(w,home)/10000,"price and wage indices feed microeconomy");
        PersonLife.Profile current=w.profile(id);
        check(Finance.dailyWage(w,id)==Economy.indexedWage(w,home,22000+(current.knowledge()+current.administration())*35L),"actual private wage follows local index");
        long expectedCost=Economy.indexedCost(w,home,w.accounts().get(id).budget().dailyCost);
        e.act(PersonLife.Action.REST,0);
        check(w.accounts().get(id).accruedCost()==expectedCost,"next month personal daily expenses reflect local CPI");
        check(Economy.personalTax(400000)==0&&Economy.personalTax(700000)==15000&&Economy.personalTax(800000)==27000,"fictional progressive personal income tax");
        World salary=Scenario.create(54,"纳税测试","女",27,new PersonLife.Setup(PersonLife.Education.MASTER,PersonLife.Background.PROFESSIONAL,PersonLife.Trait.DILIGENT,PersonLife.Occupation.TECHNICIAN,false));
        long salaryId=salary.playerId();Engine salaried=new Engine(salary);
        for(int i=0;i<31;i++)salaried.act(i%2==0?PersonLife.Action.WORK:PersonLife.Action.REST,0);
        long income=salary.journal().stream().filter(j->j.ownerId()==salaryId&&j.type()==Finance.Type.INCOME).mapToLong(Finance.Entry::cashDelta).sum();
        long paidTax=-salary.journal().stream().filter(j->j.ownerId()==salaryId&&j.type()==Finance.Type.PERSONAL_TAX).mapToLong(Finance.Entry::cashDelta).sum();
        check(paidTax>0&&paidTax==Economy.personalTax(income),"personal income tax is actually posted to personal ledger");
        e.advance(27);
        check(Economy.growth(w,root,false)!=null&&Economy.inflation(w,root)!=null&&Economy.history(w,root,12).size()==2&&Economy.growth(w,root,true)==null,"real growth and inflation history without fictitious year-on-year data");
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(SaveStore.decode(SaveStore.encode(w)))),"economic histories roundtrip");
        e.advance((int)(LocalDate.of(2026,2,1).toEpochDay()-w.date().toEpochDay()));
        check(Economy.growth(w,root,true)!=null&&Economy.history(w,root,12).size()==12,"year-on-year GDP available only after comparable year");
        Economy.Treasury t=w.treasuries.get(root);
        w.treasuries.put(root,new Economy.Treasury(root,t.cash()+1,t.debt()));
        boolean rejected=false;try{w.validate();}catch(IllegalStateException ex){rejected=true;}
        check(rejected,"treasury tampering detected");
        try(InputStream in=WorldTest.class.getResourceAsStream("/v4-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v4 fixture");
            World legacy=SaveStore.decode(in.readAllBytes());long pid=legacy.playerId();
            check(legacy.date().equals(Scenario.START.plusDays(45))&&legacy.economyStarted().equals(legacy.date())&&legacy.macroHistory().isEmpty()&&legacy.applications().size()==1&&Finance.fund(legacy,pid)>0,"real V4 migration preserves personnel and finance");
            long d=LocalDate.of(2025,3,1).toEpochDay()-legacy.date().toEpochDay();
            new Engine(legacy).advance((int)d);
            Economy.Snapshot partial=Economy.report(legacy,Economy.countryId(legacy));
            check(partial.month().equals(LocalDate.of(2025,2,1))&&partial.days()==d&&Economy.growth(legacy,Economy.countryId(legacy),false)==null,"migration prorates first macro month");
        }
    }
    private static void governanceTests() throws Exception {
        World w=Scenario.create(491,"治理测试","男",24);
        long home=w.player().regionId(), civilian=w.playerId();
        check(w.governance().size()==22&&w.governanceSpending().isEmpty(),"22 local administrations with no fabricated history");
        byte[] before=SaveStore.encode(w);boolean rejected=false;
        try{Governance.submitBudget(w,home,Governance.Preset.LIVELIHOOD.spec);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected&&Arrays.equals(before,SaveStore.encode(w)),"civilian cannot appropriate public funds");
        rejected=false;try{Governance.propose(w,home,home,Governance.ProjectType.SCHOOL);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected&&Arrays.equals(before,SaveStore.encode(w)),"civilian cannot propose official project");
        rejected=false;try{new Governance.Spec(100,80,10,5,5);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected,"budget allocation limits enforced");
        long area=w.regions().values().stream().filter(r->r.kind()==RegionKind.COUNTY&&Governance.chief(w,r.id())!=0&&w.persons().get(Governance.chief(w,r.id())).age(w.date())<55).findFirst().orElseThrow().id();
        long head=Governance.chief(w,area);w.setPlayer(head);
        long personal=Finance.cash(w,head),treasury=w.treasuries().get(area).cash();
        Governance.Spec spec=Governance.Preset.LIVELIHOOD.spec;
        Governance.submitBudget(w,area,spec);
        check(Governance.plan(w,area,w.date()).equals(Governance.Preset.BALANCED.spec)&&Governance.plan(w,area,w.date().plusMonths(1)).equals(spec),"chief budget takes effect next full month");
        check(Finance.cash(w,head)==personal&&w.treasuries().get(area).cash()==treasury,"budget authorization does not transfer cash");
        check(!Governance.mayBudget(w,head,Economy.countryId(w))&&!Governance.mayApprove(w,head,Economy.countryId(w)),"chief authority restricted to own government");
        long target=w.regions().values().stream().filter(r->r.parentId()==area).findFirst().orElseThrow().id();
        Governance.propose(w,area,target,Governance.ProjectType.SCHOOL);
        Governance.Project p=w.projects().values().iterator().next();long project=p.id();
        check(p.status()==Governance.ProjectStatus.PROPOSED&&p.funded()==0&&p.work()==0,"proposal alone does not spend or build");
        rejected=false;try{Governance.propose(w,area,target,Governance.ProjectType.SCHOOL);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected,"duplicate open project rejected");
        Governance.decideProject(w,project,true);Governance.focus(w,project);
        Engine e=new Engine(w);
        e.act(PersonLife.Action.WORK,0);
        check(w.projects().get(project).work()>0&&w.governanceFocus()==project,"daily work advances approved selected project");
        for(int i=1;i<31;i++)e.act(i%2==0?PersonLife.Action.WORK:PersonLife.Action.REST,0);
        Governance.Spend jan=Governance.lastSpend(w,area);Economy.FiscalReport fiscal=Economy.lastFiscal(w,area);
        check(jan.spec().equals(Governance.Preset.BALANCED.spec)&&jan.operations()==fiscal.operations()&&jan.investment()==fiscal.investment()&&jan.projectFunding()>0,"project funding reconciles inside existing fiscal spending");
        for(int i=0;i<28;i++)e.act(i%2==0?PersonLife.Action.WORK:PersonLife.Action.REST,0);
        Governance.Spend feb=Governance.lastSpend(w,area);
        check(feb.spec().equals(spec)&&feb.projectFunding()<=feb.service()*65/100,"approved budget changes next month with funding cap");
        Governance.propose(w,area,target,Governance.ProjectType.CLINIC);
        long cancel=w.projects().values().stream().filter(q->q.authorId()==head&&q.type()==Governance.ProjectType.CLINIC).findFirst().orElseThrow().id();
        Governance.decideProject(w,cancel,true);
        for(int i=0;i<31;i++)e.act(i%2==0?PersonLife.Action.WORK:PersonLife.Action.REST,0);
        long sunk=w.projects().get(cancel).funded();Governance.cancel(w,cancel);
        check(sunk>0&&w.projects().get(cancel).funded()==sunk&&w.projects().get(cancel).status()==Governance.ProjectStatus.CANCELLED,"cancellation preserves historical public expenses");
        for(int i=0;i<240&&w.projects().get(project).status()!=Governance.ProjectStatus.COMPLETED;i++)e.act(i%2==0?PersonLife.Action.WORK:PersonLife.Action.REST,0);
        p=w.projects().get(project);
        check(p.status()==Governance.ProjectStatus.COMPLETED&&p.funded()==p.cost()&&p.work()==p.requiredWork()&&w.governanceFocus()==0,"completion requires fully funded and implemented project");
        check(w.projects().get(cancel).funded()==sunk&&w.projectFunding().stream().filter(f->f.projectId()==project).mapToLong(Governance.Funding::amount).sum()==p.cost(),"funding ledger exact and cancelled project not funded again");
        check(w.governanceReviews().size()==w.governanceSpending().size()&&Governance.reviews(w,area,12).stream().anyMatch(r->r.completed()>0),"monthly governance reviews record completion");
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(SaveStore.decode(SaveStore.encode(w)))),"schema 6 governance roundtrip");
        World staffWorld=Scenario.create(491,"治理权限","女",25);
        new Engine(staffWorld).advance(30);
        long staff=staffWorld.persons().values().stream().mapToLong(Person::id).filter(pid->Governance.role(staffWorld,pid)==Bureaucracy.Role.STAFF&&Governance.chief(staffWorld,Governance.jurisdiction(staffWorld,pid))!=0).findFirst().orElseThrow();
        staffWorld.setPlayer(staff);long local=Governance.jurisdiction(staffWorld,staff);
        check(!Governance.mayBudget(staffWorld,staff,local)&&!Governance.mayApprove(staffWorld,staff,local)&&Governance.mayProject(staffWorld,staff,local,local),"staff may propose but not authorize spending");
        Governance.propose(staffWorld,local,local,Governance.ProjectType.WELFARE);
        long proposal=staffWorld.projects().values().iterator().next().id();
        rejected=false;try{Governance.decideProject(staffWorld,proposal,true);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected,"staff cannot approve own proposal");
        new Engine(staffWorld).advance(7);
        check(staffWorld.projects().get(proposal).status()==Governance.ProjectStatus.ACTIVE&&staffWorld.projects().get(proposal).decidedBy()!=staff,"NPC chief conducts actual seven day review");
        World deputies=Scenario.create(491,"副职权限","女",25);
        new Engine(deputies).advance(150);
        long deputy=deputies.persons().values().stream().mapToLong(Person::id).filter(pid->Governance.role(deputies,pid)==Bureaucracy.Role.DEPUTY&&Governance.chief(deputies,Governance.jurisdiction(deputies,pid))!=0&&Governance.pendingBudget(deputies,Governance.jurisdiction(deputies,pid))==null&&Governance.budgetBlock(deputies,pid,Governance.jurisdiction(deputies,pid),Governance.Preset.AUSTERITY.spec)==null).findFirst().orElseThrow();
        deputies.setPlayer(deputy);long district=Governance.jurisdiction(deputies,deputy);
        Governance.submitBudget(deputies,district,Governance.Preset.AUSTERITY.spec);
        Governance.BudgetOrder pending=Governance.pendingBudget(deputies,district);
        check(pending!=null&&!Governance.mayApprove(deputies,deputy,district),"deputy budget is submitted for external approval");
        new Engine(deputies).advance(7);
        check(deputies.budgetOrders().get(pending.id()).status()==Governance.Decision.APPROVED&&deputies.budgetOrders().get(pending.id()).decidedBy()!=deputy,"NPC chief approves deputy's austerity plan");
        try(InputStream in=WorldTest.class.getResourceAsStream("/v5-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v5 fixture");
            World legacy=SaveStore.decode(in.readAllBytes());
            check(legacy.date().equals(Scenario.START.plusDays(75))&&legacy.governanceStarted().equals(legacy.date())&&legacy.governanceSpending().isEmpty()&&legacy.macroHistory().size()==44,"real V5 migration preserves macro history without fabricated governance reports");
            int days=(int)(LocalDate.of(2025,4,1).toEpochDay()-legacy.date().toEpochDay());
            new Engine(legacy).advance(days);
            check(Governance.reviews(legacy,Economy.countryId(legacy),1).get(0).days()==days&&legacy.governanceSpending().size()==22,"first governance review after migration prorated");
        }
    }

    private static void politicsTests()throws Exception{
        World w=Scenario.create(491,"组织测试","女",28,new PersonLife.Setup(PersonLife.Education.DOCTOR,PersonLife.Background.PROFESSIONAL,PersonLife.Trait.DILIGENT,PersonLife.Occupation.OFFICE,false));
        long id=w.playerId(),region=Politics.branch(w,id);
        PersonLife.Profile p=w.profile(id);
        w.profiles.put(id,new PersonLife.Profile(p.education(),p.background(),p.trait(),p.occupation(),100,100,100,100,100,p.health(),100,0,p.mood(),0,0,0,0,0,p.lastAction(),p.career()));
        check(Politics.party(w)!=0&&w.committees().size()==22&&w.politics().size()==101&&!Politics.member(w,id),"22 political branches, independent membership");
        byte[] before=SaveStore.encode(w);boolean rejected=false;
        try{Politics.convene(w,Politics.Agenda.LIVELIHOOD);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected&&Arrays.equals(before,SaveStore.encode(w)),"civilian without committee authority cannot convene");
        Politics.apply(w);Politics.Application application=Politics.pending(w,id);
        check(application!=null&&!Politics.member(w,id),"membership must pass actual approval");
        rejected=false;try{Politics.apply(w);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected,"duplicate political membership application rejected");
        Engine e=new Engine(w);e.advance(29);
        check(!Politics.member(w,id),"membership not approved before 30-day deadline");
        e.advance(1);
        check(Politics.member(w,id)&&w.politicalApplications().get(application.id()).status()==Politics.ApplicationStatus.APPROVED&&Bureaucracy.currentPosition(w,id)==0&&!Governance.mayBudget(w,id,region),"organization membership never grants administrative office or budget authority");
        List<Person> contacts=Politics.contacts(w,id);check(!contacts.isEmpty(),"same branch contact scope");
        long target=contacts.get(0).id(),cash=Finance.cash(w,id);LocalDate date=w.date();
        if(Politics.contactBlock(w,id,target)!=null)e.act(PersonLife.Action.REST,0);
        date=w.date();e.cooperate(target);
        check(w.date().equals(date.plusDays(1))&&Politics.tie(w,target,id).trust()>50&&Politics.tie(w,id,target).cooperation()>0,"organization contact costs a day and creates directional ties");
        rejected=false;try{e.cooperate(target);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected,"organization contact cooldown");
        e.advance((int)(LocalDate.of(2025,4,1).toEpochDay()-w.date().toEpochDay()));
        check(Politics.standing(w,id)==Politics.Standing.SECRETARY||Politics.standing(w,id)==Politics.Standing.COMMITTEE,"qualified member appointed to separate committee roster");
        Politics.Meeting meeting=Politics.openMeeting(w,region);
        if(meeting==null){Politics.convene(w,Politics.Agenda.LIVELIHOOD);meeting=Politics.openMeeting(w,region);}
        long mid=meeting.id();long publicCash=w.treasuries().get(region).cash(),personalCash=Finance.cash(w,id);
        Politics.vote(w,mid,Politics.Vote.SUPPORT);
        check(w.politicalMeetings().get(mid).voted(id)&&w.treasuries().get(region).cash()==publicCash&&Finance.cash(w,id)==personalCash,"voting records opinion without moving money");
        rejected=false;try{Politics.vote(w,mid,Politics.Vote.OPPOSE);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected,"duplicate ballot rejected");
        World saved=SaveStore.decode(SaveStore.encode(w));
        e.advance(7);new Engine(saved).advance(7);
        meeting=w.politicalMeetings().get(mid);
        check(meeting.status()!=Politics.MeetingStatus.OPEN&&(meeting.status()==Politics.MeetingStatus.PASSED)==(meeting.count(Politics.Vote.SUPPORT)*2>meeting.voters().size())&&meeting.ballots().size()>1,"NPC ballots and majority result closed after seven days");
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(saved)),"political meetings continue deterministically after reload");
        if(meeting.status()==Politics.MeetingStatus.PASSED)check(Politics.advisory(w,region)==meeting.agenda(),"passed meeting supplies advisory agenda");
        else check(Politics.advisory(w,region)==null,"failed meeting has no policy advisory");
        check(Politics.appointmentModifier(w,id,0)==0,"party status does not affect entry exam scoring");
        Politics.leave(w);
        check(!Politics.member(w,id)&&Politics.standing(w,id)==Politics.Standing.NONE&&w.politicalMeetings().get(mid).voted(id)&&Bureaucracy.currentPosition(w,id)==0,"exit retains ballot history and never changes civil employment");
        check(w.committees().values().stream().noneMatch(c->c.members().contains(id)),"committee seat vacated on leaving organization");
        e.advance((int)(LocalDate.of(2025,7,1).toEpochDay()-w.date().toEpochDay()));
        int adopted=0;
        for(Region r:w.regions().values()){
            long area=r.id();Politics.Agenda advice=Politics.advisory(w,area);
            Economy.FiscalReport f=Economy.lastFiscal(w,area);
            if(advice==null||Governance.chief(w,area)==0||f==null||f.borrowing()>0||w.treasuries().get(area).debt()>Math.max(1,f.tax())*48L)continue;
            if(Governance.plan(w,area,w.date().plusMonths(1)).equals(advice.preset.spec))adopted++;
        }
        check(adopted>0,"actual NPC government budget incorporates passed advice subject to solvency");

        World npc=Scenario.create(491,"干部关系","男",24);
        List<Long> heads=new ArrayList<>();for(Person person:npc.persons().values())if(Governance.jurisdiction(npc,person.id())!=0)heads.add(person.id());
        long a=heads.get(0),b=heads.get(1);
        Politics.competition(npc,List.of(new Bureaucracy.Score(a,40,20,0,0,0,0,0),new Bureaucracy.Score(b,40,20,0,0,0,0,0)));
        check(Politics.tie(npc,a,b).rivalry()>0&&Politics.tie(npc,b,a).rivalry()>0,"actual competing office candidates gain rivalry");
        Politics.Profile old=npc.politics.get(a);npc.politics.put(a,new Politics.Profile(a,old.joined(),100,old.lastContact()));
        check(Politics.appointmentModifier(npc,a,b)>0&&Politics.appointmentModifier(npc,a,b)<=4,"political reputation influences incumbents with bounded modifier");
        npc.validate();
        try(InputStream in=WorldTest.class.getResourceAsStream("/v6-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v6 fixture");
            World legacy=SaveStore.decode(in.readAllBytes());
            check(legacy.date().equals(Scenario.START.plusDays(120))&&legacy.politicsStarted().equals(legacy.date())&&legacy.politicalMeetings().isEmpty()&&legacy.governanceReviews().size()==88,"real V6 migration retains governance and does not invent political history");
            check(legacy.openings().values().stream().flatMap(o->o.top().stream()).allMatch(score->score.politics()==0),"old candidate scores preserved with zero new modifier");
            new Engine(legacy).advance(100);
            check(!legacy.politicalMeetings().isEmpty()&&Arrays.equals(SaveStore.encode(legacy),SaveStore.encode(SaveStore.decode(SaveStore.encode(legacy)))),"migrated world continues and persists political state");
        }
    }

    private static void integrityTests()throws Exception{
        World w=Scenario.create(491,"私人利益测试","男",24);
        long id=w.playerId(),home=w.player().regionId(),cash=Finance.cash(w,id),worth=Finance.netWorth(w,id);
        long publicCash=w.treasuries().get(home).cash();
        Integrity.buy(w,home,Integrity.VentureKind.INDUSTRY,200_000);
        Integrity.Stake stake=Integrity.stakes(w,id).get(0);long asset=stake.assetId();
        check(Finance.cash(w,id)==cash-200_000&&Finance.netWorth(w,id)==worth&&Integrity.value(w,stake)==200_000&&w.treasuries().get(home).cash()==publicCash,"private stake purchase exchanges cash for asset, never public money");
        check(w.journal().get(w.journal().size()-1).type()==Finance.Type.VENTURE_BUY&&Integrity.duty(w,id)==null,"civilian investment linked to real ledger, no official disclosure duty");
        byte[] snapshot=SaveStore.encode(w);boolean rejected=false;
        try{Integrity.buy(w,home,Integrity.VentureKind.INDUSTRY,200_000);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected&&Arrays.equals(snapshot,SaveStore.encode(w)),"duplicate investment rejected atomically");
        Engine e=new Engine(w);e.advance(31);
        check(w.stakeMoves().stream().anyMatch(m->m.stakeId()==asset&&m.kind()==Integrity.MoveKind.VALUATION),"monthly private holding valued using actual regional economy");
        e.advance(150);
        check(Integrity.dividends(w,asset)>0&&w.journal().stream().anyMatch(j->j.ownerId()==id&&j.type()==Finance.Type.VENTURE_DIVIDEND),"actual dividend income recorded in general cash ledger");
        long v=Integrity.value(w,stake),before=Finance.cash(w,id);
        Integrity.sell(w,asset);
        check(Finance.cash(w,id)==before+v&&Integrity.stakes(w,id).isEmpty()&&Integrity.proceeds(w,asset)==v&&w.stakes().get(asset).closed()!=null,"sale realizes value and retains historic holding");
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(SaveStore.decode(SaveStore.encode(w)))),"investment and transactions persist");
        World chiefWorld=Scenario.create(491,"回避测试","男",24);
        long area=chiefWorld.regions().values().stream().filter(r->r.kind()==RegionKind.COUNTY&&Governance.chief(chiefWorld,r.id())!=0&&Governance.chief(chiefWorld,r.parentId())!=0&&chiefWorld.persons().get(Governance.chief(chiefWorld,r.id())).age(chiefWorld.date())<55).findFirst().orElseThrow().id();
        long chief=Governance.chief(chiefWorld,area),parentChief=Governance.chief(chiefWorld,chiefWorld.regions().get(area).parentId());
        chiefWorld.setPlayer(chief);
        long target=chiefWorld.regions().values().stream().filter(r->r.parentId()==area).findFirst().orElseThrow().id();
        Integrity.buy(chiefWorld,target,Integrity.VentureKind.SERVICES,100_000);
        long sid=Integrity.stakes(chiefWorld,chief).get(0).assetId();
        check(Integrity.duty(chiefWorld,chief).due().equals(chiefWorld.date().plusDays(30)),"official local interests trigger 30-day reporting duty");
        Integrity.declare(chiefWorld);Integrity.Duty d=Integrity.duty(chiefWorld,chief);
        check(d.due()==null&&chiefWorld.declarations().get(d.declarationId()).stakes().contains(sid),"actual declaration captures private and household interests");
        Governance.propose(chiefWorld,area,target,Governance.ProjectType.SCHOOL);
        long project=chiefWorld.projects().values().iterator().next().id();
        check(Integrity.projectConflicts(chiefWorld,chief,chiefWorld.projects().get(project)).equals(List.of(sid)),"project overlap recognized by location and sector");
        rejected=false;try{Governance.decideProject(chiefWorld,project,true);}catch(IllegalArgumentException x){rejected=true;}
        check(rejected&&chiefWorld.projects().get(project).funded()==0&&chiefWorld.projects().get(project).status()==Governance.ProjectStatus.PROPOSED,"conflicted chief cannot authorize own related project");
        Integrity.recuse(chiefWorld,Integrity.ReferralKind.PROJECT,project);
        Governance.submitBudget(chiefWorld,area,Governance.Preset.LIVELIHOOD.spec);
        Governance.BudgetOrder order=Governance.pendingBudget(chiefWorld,area);
        check(order!=null&&Integrity.referral(chiefWorld,Integrity.ReferralKind.BUDGET,order.id())!=null,"conflicted budget automatically referred rather than self-approved");
        Engine ce=new Engine(chiefWorld);ce.advance(6);
        check(chiefWorld.projects().get(project).status()==Governance.ProjectStatus.PROPOSED,"referral remains pending through waiting period");
        ce.advance(1);
        Integrity.Referral referral=Integrity.referral(chiefWorld,Integrity.ReferralKind.PROJECT,project);
        check(referral.status()==Integrity.ReferralStatus.APPROVED&&referral.reviewer()==parentChief&&chiefWorld.projects().get(project).decidedBy()==parentChief&&!Governance.canWork(chiefWorld,chief,chiefWorld.projects().get(project)),"independent upper authority approves, conflicted official barred from execution");
        check(Integrity.referral(chiefWorld,Integrity.ReferralKind.BUDGET,order.id()).status()==Integrity.ReferralStatus.APPROVED&&Governance.plan(chiefWorld,area,chiefWorld.date().plusMonths(1)).equals(Governance.Preset.LIVELIHOOD.spec),"independent budget review preserves effective-month rule");
        long relative=chiefWorld.persons().values().stream().filter(p->p.id()!=chief&&p.householdId()==chiefWorld.persons().get(chief).householdId()).findFirst().orElseThrow().id();
        chiefWorld.setPlayer(relative);Integrity.buy(chiefWorld,target,Integrity.VentureKind.CONSTRUCTION,100_000);chiefWorld.setPlayer(chief);
        long familyStake=Integrity.stakes(chiefWorld,relative).get(0).assetId();
        check(Integrity.conflicts(chiefWorld,chief,target,Governance.Category.INFRA).contains(familyStake)&&Integrity.familyConflict(chiefWorld,chief,relative)&&Integrity.duty(chiefWorld,chief).due()!=null,"cohabiting relative's actual investment triggers conflict and updated report");
        ce=new Engine(chiefWorld);ce.advance(30);
        Integrity.Case audit=Integrity.openCase(chiefWorld,chief);
        check(audit!=null&&audit.evidence().contains(familyStake)&&Integrity.promotionBlock(chiefWorld,chief)!=null,"late report opens documented fact-review case and holds promotion");
        Integrity.declare(chiefWorld);ce.advance(14);
        check(chiefWorld.integrityCases().get(audit.id()).status()==Integrity.CaseStatus.WARNING&&Integrity.promotionBlock(chiefWorld,chief)==null,"corrected first overdue filing yields warning after full review");
        Integrity.buy(chiefWorld,target,Integrity.VentureKind.INDUSTRY,100_000);
        ce.advance(44);
        Integrity.Case second=chiefWorld.integrityCases().values().stream().filter(c->c.subject()==chief&&c.status()==Integrity.CaseStatus.REPRIMAND).findFirst().orElseThrow();
        check(second.promotionBlockedUntil().equals(second.closed().plusDays(90))&&Integrity.promotionBlock(chiefWorld,chief)!=null,"uncorrected repeat failure imposes 90 day appointment restriction");
        ce.advance(44);
        check(chiefWorld.integrityCases().values().stream().anyMatch(c->c.subject()==chief&&c.status()==Integrity.CaseStatus.DISMISSAL)&&Bureaucracy.currentPosition(chiefWorld,chief)==0&&Integrity.duty(chiefWorld,chief)==null&&Integrity.promotionBlock(chiefWorld,chief)!=null,"repeated documented noncompliance causes dismissal and clears actual job authority");
        check(Arrays.equals(SaveStore.encode(chiefWorld),SaveStore.encode(SaveStore.decode(SaveStore.encode(chiefWorld)))),"disclosures, referrals and sanctions survive schema 8 roundtrip");
        World former=Scenario.create(491,"离任核查","女",24);
        long local=former.regions().values().stream().filter(r->r.kind()==RegionKind.COUNTY&&Governance.chief(former,r.id())!=0).findFirst().orElseThrow().id();
        long formerHead=Governance.chief(former,local);former.setPlayer(formerHead);
        Integrity.buy(former,local,Integrity.VentureKind.INDUSTRY,100_000);
        LocalDate originalDue=Integrity.duty(former,formerHead).due();
        Bureaucracy.resign(former);
        check(Bureaucracy.currentPosition(former,formerHead)==0&&Integrity.duty(former,formerHead).due().equals(originalDue),"resignation preserves outstanding former-office filing duty");
        new Engine(former).advance(30);
        Integrity.Case formerCase=Integrity.openCase(former,formerHead);
        check(formerCase!=null,"departed official remains subject to factual inquiry on outstanding duty");
        Integrity.declare(former);new Engine(former).advance(14);
        check(former.integrityCases().get(formerCase.id()).status()==Integrity.CaseStatus.WARNING&&Integrity.duty(former,formerHead)==null,"former official can correct filing and conclude outstanding duty");
        try(InputStream in=WorldTest.class.getResourceAsStream("/v7-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v7 fixture");World legacy=SaveStore.decode(in.readAllBytes());
            check(legacy.date().equals(Scenario.START.plusDays(130))&&legacy.integrityStarted().equals(legacy.date())&&!legacy.politicalMeetings().isEmpty()&&legacy.stakes().isEmpty()&&legacy.integrityCases().isEmpty(),"real V7 migration preserves politics and creates no fabricated investigations or investments");
            new Engine(legacy).advance(100);check(Arrays.equals(SaveStore.encode(legacy),SaveStore.encode(SaveStore.decode(SaveStore.encode(legacy)))),"migrated world continues with integrity module");
        }
    }

    private static void familyAffinity(World w,long a,long b){
        for(long from:new long[]{a,b}){
            long to=from==a?b:a;Relationship old=FamilyLife.relation(w,from,to);long key=old==null?w.allocate():old.id();
            w.relationships.put(key,new Relationship(key,from,to,old==null?"朋友":old.kind(),85,85,w.date(),old==null?0:old.interactions()));
        }
    }
    private static void advanceTo(World w,LocalDate date){
        while(w.date().isBefore(date))new Engine(w).advance((int)Math.min(3660,date.toEpochDay()-w.date().toEpochDay()));
    }
    private static void familyTests()throws Exception{
        World w=Scenario.create(491,"家庭发展测试","女",28,new PersonLife.Setup(PersonLife.Education.MASTER,PersonLife.Background.PROFESSIONAL,PersonLife.Trait.DILIGENT,PersonLife.Occupation.OFFICE,true));
        long player=w.playerId(),oldHouse=w.player().householdId();
        List<Person> parents=PersonLife.household(w,player);
        check(parents.size()==2&&FamilyLife.closeKin(w,player,parents.get(0).id())&&FamilyLife.partner(w,parents.get(0).id())==parents.get(1).id(),"initial explicit parents and marriage migrated into family graph");
        check(FamilyLife.datingBlock(w,player,parents.get(0).id())!=null,"close family excluded from romance");
        Person candidate=w.persons().values().stream().filter(p->p.id()!=player&&p.gender().equals("男")&&p.regionId()==w.player().regionId()&&p.householdId()!=oldHouse&&p.age(w.date())<=43&&FamilyLife.activeUnion(w,p.id())==null).findFirst().orElseThrow();
        long mate=candidate.id(),mateOldHouse=candidate.householdId();
        boolean rejected=false;try{FamilyLife.date(w,mate);}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"romance needs mutual affection and trust");
        familyAffinity(w,player,mate);FamilyLife.date(w,mate);
        check(FamilyLife.activeUnion(w,player).status()==FamilyLife.UnionStatus.DATING&&FamilyLife.partner(w,mate)==player,"bilateral dating record");
        rejected=false;try{FamilyLife.marry(w);}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"marriage requires elapsed relationship duration");
        Finance.contribute(w,10_000);LocalDate contributionDate=w.date();
        Engine e=new Engine(w);e.advance(30);
        familyAffinity(w,player,mate);
        long fund=Finance.fund(w,player);
        FamilyLife.marry(w);
        long newHouse=w.player().householdId();
        check(newHouse!=oldHouse&&newHouse!=mateOldHouse&&newHouse==w.persons().get(mate).householdId()&&FamilyLife.activeUnion(w,player).status()==FamilyLife.UnionStatus.MARRIED,"marriage creates an independent shared household");
        var indexedHistory=new FamilyLife.ResidenceHistory(w);
        check(indexedHistory.households(player,w.date()).equals(FamilyLife.householdsOn(w,player,w.date()))&&indexedHistory.member(player,oldHouse,w.date())&&indexedHistory.member(player,newHouse,w.date()),"indexed historical finance verification preserves both residences on move date");
        check(w.accounts().containsKey(newHouse)&&Finance.cash(w,newHouse)==0&&Finance.fund(w,player)==fund&&w.accounts().containsKey(oldHouse)&&FamilyLife.memberOn(w,player,oldHouse,contributionDate),"marriage preserves personal investments and historical family ledger");
        familyAffinity(w,player,mate);
        FamilyLife.planChild(w);FamilyLife.Pregnancy p=FamilyLife.pregnancy(w,player);
        check(p!=null&&p.child()==0&&p.due().equals(w.date().plusDays(280)),"planned birth scheduled rather than instant child");
        rejected=false;try{FamilyLife.planChild(w);}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"duplicate birth plan rejected");
        e.advance(279);
        check(w.pregnancies().get(p.id()).child()==0,"birth not before scheduled date");
        World reloaded=SaveStore.decode(SaveStore.encode(w));
        e.advance(1);new Engine(reloaded).advance(1);
        long child=w.pregnancies().get(p.id()).child();
        check(child!=0&&w.persons().get(child).birth().equals(p.due())&&w.persons().get(child).householdId()==newHouse&&FamilyLife.parentOf(w,player,child)&&FamilyLife.parentOf(w,mate,child),"birth creates a real child with both parents");
        check(w.accounts().containsKey(child)&&w.cadres().containsKey(child)&&w.politics().containsKey(child)&&Finance.cash(w,child)==0&&Finance.dailyWage(w,child)==0,"newborn has every required profile and independent zero-balance account");
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(reloaded)),"pending birth deterministic after reload");
        check(PersonLife.blocked(w,child,PersonLife.Action.WORK,0)!=null&&FamilyLife.datingBlock(w,player,child)!=null,"child cannot work, borrow into career, or enter adult romance");
        e.advance(1);
        check(w.accounts().get(child).accruedIncome()==0&&w.accounts().get(child).accruedCost()==0&&FamilyLife.childDailyCost(w,child)>0&&w.accounts().get(newHouse).accruedCost()>0,"child maintenance billed to household not child");
        FamilyLife.Illness illness=FamilyLife.openIllness(w,player,2);
        long beforeDate=w.date().toEpochDay();e.seekCare(player);
        check(w.date().toEpochDay()==beforeDate+1&&w.illnesses().get(illness.id()).treated()!=null&&w.lifeCosts().stream().anyMatch(c->c.owner()==player&&c.kind()==FamilyLife.CostKind.HEALTHCARE),"health treatment consumes a day and posts actual expense");
        advanceTo(w,w.illnesses().get(illness.id()).due());
        check(w.illnesses().get(illness.id()).recovered()!=null&&FamilyLife.illness(w,player)==null,"health event recovers at recorded date");
        FamilyLife.applyJob(w,PersonLife.Occupation.INDEPENDENT);
        FamilyLife.Job job=FamilyLife.pendingJob(w,player);
        e.advance(7);
        check(w.jobs().get(job.id()).status()==FamilyLife.JobStatus.HIRED&&w.profile(player).occupation()==PersonLife.Occupation.INDEPENDENT&&Finance.dailyWage(w,player)>0,"private job application changes occupation and income after deadline");
        FamilyLife.separate(w);
        check(FamilyLife.partner(w,player)==0&&w.player().householdId()==newHouse&&w.persons().get(mate).householdId()!=newHouse&&w.persons().get(child).householdId()==newHouse&&FamilyLife.parentOf(w,mate,child),"separation preserves child household and both parental ties");
        advanceTo(w,w.date().withDayOfMonth(1).plusMonths(1));
        check(w.journal().stream().anyMatch(j->j.type()==Finance.Type.CHILD_SUPPORT&&j.ownerId()==mate&&j.otherOwnerId()==newHouse),"nonresident parent contributes actual child support");
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(SaveStore.decode(SaveStore.encode(w)))),"family, health, jobs and historical cash transfers roundtrip");
        LocalDate birth=w.persons().get(child).birth();
        advanceTo(w,birth.plusYears(6));
        check(w.profile(child).education()==PersonLife.Education.PRIMARY&&w.profile(child).occupation()==PersonLife.Occupation.STUDENT&&Finance.dailyWage(w,child)==0,"six-year child development enters school without salary");
        advanceTo(w,birth.plusYears(12));
        check(w.profile(child).education()==PersonLife.Education.LOWER_SECONDARY,"twelve-year secondary education milestone");
        advanceTo(w,birth.plusYears(15));
        check(w.profile(child).education()==PersonLife.Education.SECONDARY&&FamilyLife.educationBlock(w,child,FamilyLife.SchoolTrack.HIGHER)==null,"fifteen-year guardian education choice");
        FamilyLife.education(w,child,FamilyLife.SchoolTrack.HIGHER);
        advanceTo(w,birth.plusYears(18));
        check(FamilyLife.dependent(w,child)&&w.profile(child).occupation()==PersonLife.Occupation.STUDENT&&Finance.dailyWage(w,child)==0,"higher education track continues support through age 18");
        advanceTo(w,birth.plusYears(21));
        check(!FamilyLife.dependent(w,child)&&w.profile(child).education()==PersonLife.Education.BACHELOR&&w.profile(child).occupation()==PersonLife.Occupation.TEACHER&&Finance.dailyWage(w,child)>0,"child graduates into independent salaried career after 21 simulated years");
        World moved=Scenario.create(491,"跨户申报测试","男",24);
        long mover=moved.playerId(),home=moved.player().regionId(),originalHouse=moved.player().householdId();
        long official=PersonLife.household(moved,mover).stream().filter(q->Governance.jurisdiction(moved,q.id())!=0).findFirst().orElseThrow().id();
        Integrity.buy(moved,home,Integrity.VentureKind.INDUSTRY,100_000);long interest=Integrity.stakes(moved,mover).get(0).assetId();
        moved.setPlayer(official);Integrity.declare(moved);long declaration=Integrity.duty(moved,official).declarationId();moved.setPlayer(mover);
        Person newMate=moved.persons().values().stream().filter(q->q.id()!=mover&&q.regionId()==home&&q.householdId()!=originalHouse&&FamilyLife.activeUnion(moved,q.id())==null).findFirst().orElseThrow();
        familyAffinity(moved,mover,newMate.id());FamilyLife.date(moved,newMate.id());new Engine(moved).advance(30);familyAffinity(moved,mover,newMate.id());FamilyLife.marry(moved);
        check(moved.declarations().get(declaration).stakes().contains(interest)&&Integrity.householdStakes(moved,official).stream().noneMatch(s->s.assetId()==interest)&&FamilyLife.cohabitedOn(moved,official,mover,moved.declarations().get(declaration).date()),"historical integrity evidence follows actual former cohabitation after marriage");
        check(Arrays.equals(SaveStore.encode(moved),SaveStore.encode(SaveStore.decode(SaveStore.encode(moved)))),"historical household and integrity snapshots survive migration and save");
        try(InputStream in=WorldTest.class.getResourceAsStream("/v8-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v8 fixture");World legacy=SaveStore.decode(in.readAllBytes());
            check(legacy.date().equals(Scenario.START.plusDays(130))&&legacy.familyStarted().equals(legacy.date())&&!legacy.stakes().isEmpty()&&legacy.pregnancies().isEmpty()&&legacy.residences().size()==legacy.persons().size(),"real V8 migration keeps interests and reconstructs only known family roster");
            new Engine(legacy).advance(100);check(Arrays.equals(SaveStore.encode(legacy),SaveStore.encode(SaveStore.decode(SaveStore.encode(legacy)))),"migrated world continues with family module");
        }
    }

    private static void guideTests()throws Exception{
        World w=Scenario.create(491,"林澄","女",25);
        long id=w.playerId();
        check(PlayGuide.settings(w).equals(PlayGuide.defaults())&&PlayGuide.tutorial(w).size()==4&&PlayGuide.goals(w).size()==4,"default integrated dashboard");
        check(!PlayGuide.tutorial(w).get(0).achieved()&&PlayGuide.goals(w).stream().allMatch(g->g.percent()>=0&&g.percent()<=100),"progress derived and bounded");
        new Engine(w).act(PersonLife.Action.STUDY,0);
        check(PlayGuide.tutorial(w).get(0).achieved()&&PlayGuide.tutorial(w).get(1).achieved(),"tutorial reflects actual completed actions");
        byte[] before=SaveStore.encode(w);
        for(var path:PlayGuide.Path.values()){
            PlayGuide.configure(w,path,false,false);
            check(PlayGuide.goals(w).size()==4&&PlayGuide.settings(w).path()==path,"select growth path "+path);
        }
        World reloaded=SaveStore.decode(SaveStore.encode(w));
        check(PlayGuide.settings(reloaded).equals(PlayGuide.settings(w)),"guide settings persisted");
        PlayGuide.configure(w,PlayGuide.Path.BALANCED,true,true);
        check(Arrays.equals(before,SaveStore.encode(w)),"changing guide cannot alter simulation or money");
        FamilyLife.applyJob(w,PersonLife.Occupation.TEACHER);
        var job=FamilyLife.pendingJob(w,id);
        check(PlayGuide.notices(w).stream().anyMatch(n->n.key().equals("job:"+job.id())&&n.priority()==PlayGuide.Priority.WAITING&&n.due().equals(job.due())),"pending job appears with real date and route");
        World uninterrupted=SaveStore.decode(SaveStore.encode(w));
        int advanced=0;boolean sawResult=false;
        while(advanced<14){
            var result=new Engine(w).advancePlayable(14-advanced,()->false,i->{});
            check(result.advanced()>0,"existing urgent reminders do not trap resume");
            advanced+=result.advanced();
            if(result.reason().startsWith("私人招聘")){sawResult=true;check(w.date().equals(job.due()),"recruitment result interrupts exactly on due date");}
        }
        check(sawResult&&FamilyLife.pendingJob(w,id)==null&&PlayGuide.recentImportant(w,10).stream().anyMatch(e->e.text().startsWith("私人招聘")),"actual important outcome surfaced and waiting notice clears");
        new Engine(uninterrupted).advance(14);
        check(Arrays.equals(SaveStore.encode(w),SaveStore.encode(uninterrupted)),"interrupted/resumed simulation equals ordinary time advance");
        PlayGuide.configure(w,PlayGuide.Path.WEALTH,true,false);
        World expected=SaveStore.decode(SaveStore.encode(w));
        int[] progress={0};
        var result=new Engine(w).advancePlayable(90,()->progress[0]>=3,i->progress[0]=i);
        new Engine(expected).advance(3);
        check(result.advanced()==3&&result.interrupted()&&result.reason().equals("玩家暂停")&&Arrays.equals(SaveStore.encode(w),SaveStore.encode(expected)),"manual cancellation stops at validated daily checkpoint");
        result=new Engine(w).advancePlayable(30,()->false,i->{});
        new Engine(expected).advance(30);
        check(result.advanced()==30&&result.reason().isEmpty()&&Arrays.equals(SaveStore.encode(w),SaveStore.encode(expected)),"disabled auto pause preserves exact simulation");
        World illnessWorld=Scenario.create(912,"陈安","男",24);
        Engine e=new Engine(illnessWorld);
        e.register((world,phase)->{if(phase==Engine.Phase.DAILY&&world.date().equals(Scenario.START.plusDays(2)))FamilyLife.openIllness(world,world.playerId(),3);});
        var interrupted=e.advancePlayable(30,()->false,i->{});
        check(interrupted.advanced()<=2&&PlayGuide.notices(illnessWorld).stream().anyMatch(n->n.priority()==PlayGuide.Priority.URGENT),"new urgent condition interrupts at daily boundary");
        var pending=FamilyLife.illness(illnessWorld,illnessWorld.playerId());
        if(pending==null){FamilyLife.openIllness(illnessWorld,illnessWorld.playerId(),3);pending=FamilyLife.illness(illnessWorld,illnessWorld.playerId());}
        final long illnessId=pending.id();
        check(PlayGuide.notices(illnessWorld).stream().anyMatch(n->n.key().equals("illness:"+illnessId)&&n.page()==PlayGuide.Page.FAMILY),"real untreated illness creates actionable reminder");
        e.seekCare(illnessWorld.playerId());
        check(PlayGuide.notices(illnessWorld).stream().noneMatch(n->n.key().equals("illness:"+illnessId)),"treatment clears reminder");
        try(InputStream in=WorldTest.class.getResourceAsStream("/v9-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v9 fixture");
            byte[] data=in.readAllBytes();World legacy=SaveStore.decode(data);
            check(legacy.date().equals(Scenario.START.plusDays(130))&&legacy.familyStarted().equals(Scenario.START)&&legacy.player().name().equals("林澄")&&PlayGuide.settings(legacy).equals(PlayGuide.defaults()),"real V9 migration preserves family history and defaults guide");
            check(Arrays.equals(SaveStore.encode(legacy),SaveStore.encode(SaveStore.decode(SaveStore.encode(legacy)))),"V9 migration roundtrip into V10");
            new Engine(legacy).advancePlayable(30,()->false,i->{});legacy.validate();
            check(legacy.date().isAfter(Scenario.START.plusDays(130)),"migrated world remains playable");
        }
    }

    private static void balanceTests()throws Exception{
        byte[] raw;
        try(InputStream in=WorldTest.class.getResourceAsStream("/v10-legacy.jhw")){
            if(in==null)throw new AssertionError("missing v10 fixture");raw=in.readAllBytes();
        }
        World legacy=SaveStore.decode(raw);
        check(legacy.date().equals(Scenario.START.plusDays(120))&&legacy.player().name().equals("林澄")&&
            PlayGuide.settings(legacy).equals(new PlayGuide.Settings(PlayGuide.Path.WEALTH,false,false,PlayGuide.Schedule.ORIGINAL)),"real V10 migration retains settings with original schedule");
        byte[] compressed=SaveStore.encode(legacy);
        check(java.nio.ByteBuffer.wrap(compressed).getInt(4)==11&&compressed.length<raw.length/2&&
            Arrays.equals(compressed,SaveStore.encode(SaveStore.decode(compressed))),"compressed V11 snapshot preserves complete history and reduces size");
        byte[] trailing=Arrays.copyOf(compressed,compressed.length+1);
        java.nio.ByteBuffer.wrap(trailing).putInt(8,trailing.length-20);
        java.util.zip.CRC32 crc=new java.util.zip.CRC32();crc.update(trailing,20,trailing.length-20);
        java.nio.ByteBuffer.wrap(trailing).putLong(12,crc.getValue());
        boolean rejected=false;try{SaveStore.decode(trailing);}catch(IOException e){rejected=true;}
        check(rejected,"compressed trailing garbage rejected even with recomputed CRC");
        byte[] truncated=Arrays.copyOf(compressed,compressed.length-1);
        crc.reset();crc.update(truncated,20,truncated.length-20);
        java.nio.ByteBuffer.wrap(truncated).putInt(8,truncated.length-20).putLong(12,crc.getValue());
        rejected=false;try{SaveStore.decode(truncated);}catch(IOException e){rejected=true;}
        check(rejected,"truncated compression rejected even with recomputed CRC");
        World base=Scenario.create(491,"日程测试","男",24);
        Map<PlayGuide.Schedule,World> schedules=new EnumMap<>(PlayGuide.Schedule.class);
        for(var schedule:PlayGuide.Schedule.values()){
            World w=SaveStore.decode(SaveStore.encode(base));long id=w.playerId();
            PlayGuide.schedule(w,schedule);PlayGuide.configure(w,PlayGuide.Path.WEALTH,false,false);
            check(PlayGuide.settings(SaveStore.decode(SaveStore.encode(w))).schedule()==schedule,"schedule persisted independently of guide "+schedule);
            new Engine(w).advance(365);schedules.put(schedule,w);
            check(w.profile(id).health()>45&&Finance.liabilities(w,id)==0,"sample schedule remains solvent and healthy "+schedule);
        }
        long id=base.playerId();World original=schedules.get(PlayGuide.Schedule.ORIGINAL),earning=schedules.get(PlayGuide.Schedule.EARNINGS),
            learning=schedules.get(PlayGuide.Schedule.LEARNING),social=schedules.get(PlayGuide.Schedule.RELATIONSHIPS);
        check(earning.profile(id).workDays()>original.profile(id).workDays()&&Finance.netWorth(earning,id)>Finance.netWorth(original,id),"work priority earns more by spending more days working");
        check(learning.profile(id).studyDays()>original.profile(id).studyDays()&&learning.profile(id).knowledge()>original.profile(id).knowledge(),"learning priority produces real skill improvement");
        check(social.profile(id).socialDays()+social.profile(id).familyDays()>original.profile(id).socialDays()+original.profile(id).familyDays(),"relationship priority uses more available days");
        World manual=Scenario.create(491,"手动测试","男",24);PlayGuide.schedule(manual,PlayGuide.Schedule.EARNINGS);
        new Engine(manual).act(PersonLife.Action.STUDY,0);
        check(manual.profile(manual.playerId()).studyDays()==1&&manual.profile(manual.playerId()).workDays()==0,"manual action overrides automatic schedule");
        World late=Scenario.create(491,"迟入职测试","男",24);
        new Engine(late).advance(365);long player=late.playerId();
        var possible=Bureaucracy.activeOpenings(late).stream().filter(o->Bureaucracy.eligibility(late,player,o)==null).toList();
        check(!possible.isEmpty()&&possible.stream().anyMatch(o->late.positions().get(o.positionId()).name().startsWith("基层补充专员")),"annual county recruitment reopens late entry opportunity");
        for(var pos:late.positions.values())if(pos.name().startsWith("基层补充专员"))
            check(late.rules.get(pos.id()).requiredRank()==Bureaucracy.Rank.CLERK&&late.regions.get(late.organizations.get(pos.organizationId()).regionId()).kind()==RegionKind.COUNTY,"supplemental recruitment is a real county entry post");
        PlayGuide.configure(late,PlayGuide.Path.PUBLIC_SERVICE,true,true);
        check(PlayGuide.notices(late).stream().anyMatch(n->n.key().startsWith("opening:")&&n.page()==PlayGuide.Page.PERSONNEL),"available recruitment linked to career dashboard");
        new Engine(late).advance(23);
        check(PlayGuide.notices(late).stream().anyMatch(n->n.key().startsWith("opening:")&&n.priority()==PlayGuide.Priority.URGENT),"recruitment reminder becomes urgent before deadline");
        var opening=Bureaucracy.activeOpenings(late).stream().filter(o->Bureaucracy.eligibility(late,player,o)==null&&late.date().isBefore(o.deadline())).findFirst().orElseThrow();
        Bureaucracy.apply(late,opening.id());new Engine(late).advance((int)(opening.deadline().toEpochDay()-late.date().toEpochDay()));
        check(late.applications.values().stream().anyMatch(a->a.openingId()==opening.id()&&a.decided()!=null&&a.status()!=Bureaucracy.ApplicationStatus.PENDING),"supplemental post uses actual competitive appointment process");
        new Engine(late).advance(3652);
        Map<Long,Long> counts=new HashMap<>();
        for(Position pos:late.positions.values())if(pos.name().startsWith("基层补充专员"))counts.merge(pos.organizationId(),1L,Long::sum);
        check(counts.values().stream().allMatch(n->n<=3),"annual supplemental staffing has capped establishment");
        World poor=Scenario.create(912,"欠费测试","女",22,new PersonLife.Setup(PersonLife.Education.VOCATIONAL,PersonLife.Background.RURAL,PersonLife.Trait.STEADY,PersonLife.Occupation.JOBSEEKER,false));
        new Engine(poor).advance(365);
        check(poor.accounts().get(poor.player().householdId()).arrears()>0&&PlayGuide.notices(poor).stream().anyMatch(n->n.key().equals("household-arrears")),"common household arrears generate player reminder");
    }

}
