package game.jinghua.core;
import java.util.*;
import static game.jinghua.core.World.*;
import static game.jinghua.core.PersonLife.*;

/** Reproducible, headless playtest. Measurements are host timings, not Android device timings. */
public final class PlaytestProbe {
    static void show(String name,World w,long start)throws Exception{
        long id=w.playerId();Profile p=w.profile(id);var c=w.cadres().get(id);
        long eligible=Bureaucracy.activeOpenings(w).stream().filter(o->Bureaucracy.eligibility(w,id,o)==null).count();
        long selected=w.applications().values().stream().filter(a->a.status()==Bureaucracy.ApplicationStatus.SELECTED).count();
        System.out.printf(Locale.ROOT,"%s,%s,%s,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.3f%n",name,w.date(),p.occupation(),c.grade(),p.workDays(),p.studyDays(),p.familyDays(),p.socialDays(),p.health(),p.energy(),p.stress(),Finance.cash(w,id)/100,Finance.netWorth(w,id)/100,Finance.liabilities(w,id)/100,w.accounts().get(w.player().householdId()).arrears()/100,eligible,selected,w.persons().size(),w.journal().size(),SaveStore.encode(w).length,(System.nanoTime()-start)/1e9);
    }
    static void career(World w,int days){
        long id=w.playerId();
        for(int i=0;i<days;i+=30){
            if(Bureaucracy.pending(w)==null&&Integrity.promotionBlock(w,id)==null){
                var openings=Bureaucracy.activeOpenings(w).stream().filter(o->w.date().isBefore(o.deadline())&&Bureaucracy.eligibility(w,id,o)==null).sorted(Comparator.<Bureaucracy.Opening>comparingInt(o->w.rules().get(o.positionId()).requiredRank().ordinal()).reversed()).toList();
                if(!openings.isEmpty())Bureaucracy.apply(w,openings.get(0).id());
            }
            if(Integrity.duty(w,id)!=null&&Integrity.duty(w,id).due()!=null)Integrity.declare(w);
            new Engine(w).advance(Math.min(30,days-i));
        }
    }
    public static void main(String[] args)throws Exception{
        System.out.println("route,date,occupation,rank,work_days,study_days,family_days,social_days,health,energy,stress,cash_yuan,net_worth_yuan,personal_debt_yuan,household_arrears_yuan,eligible_openings,appointments,people,journal_rows,save_bytes,elapsed_sec");
        for(long seed:new long[]{491,912,20250101}){
            World w=Scenario.create(seed,"试玩角色","男",24);long t=System.nanoTime();new Engine(w).advance(365);show("automatic-"+seed,w,t);
            World c=Scenario.create(seed,"试玩角色","男",24);t=System.nanoTime();career(c,365);show("career-"+seed,c,t);
        }
        for(PlayGuide.Schedule schedule:PlayGuide.Schedule.values()){
            World w=Scenario.create(491,"日程角色","男",24);PlayGuide.schedule(w,schedule);
            long t=System.nanoTime();new Engine(w).advance(365);show("schedule-"+schedule,w,t);
        }
        World unemployed=Scenario.create(912,"求职角色","女",22,new Setup(Education.VOCATIONAL,Background.RURAL,Trait.STEADY,Occupation.JOBSEEKER,false));
        long start=System.nanoTime();FamilyLife.applyJob(unemployed,Occupation.OFFICE);Finance.budget(unemployed,Finance.Budget.FRUGAL);new Engine(unemployed).advance(365);show("jobseeker-frugal",unemployed,start);
        World delayed=Scenario.create(491,"迟入职角色","男",24);long t=System.nanoTime();
        new Engine(delayed).advance(365);career(delayed,365);show("delayed-career",delayed,t);
        World longRun=Scenario.create(491,"长程角色","女",25);start=System.nanoTime();new Engine(longRun).advance(365*5);show("five-year-auto",longRun,start);
        if(Arrays.asList(args).contains("--retirement")){
            for(int i=1;i<=8;i++){
                new Engine(longRun).advance(365*5);
                byte[] bytes=SaveStore.encode(longRun);World restored=SaveStore.decode(bytes);
                if(!Arrays.equals(bytes,SaveStore.encode(restored)))throw new IllegalStateException("long-run snapshot mismatch");
                longRun=restored;show("lifetime-"+(5+i*5)+"y",longRun,start);
            }
        }
    }
}
