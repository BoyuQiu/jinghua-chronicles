package game.jinghua.core;
import java.time.*;
import java.util.*;
import static game.jinghua.core.World.*;

/** Deterministic calendar. Future modules subscribe to boundaries in a defined order. */
public final class Engine {
    public enum Phase { DAILY, WEEKLY, MONTHLY, QUARTERLY, YEARLY }
    public interface SystemModule { void tick(World world, Phase phase); }
    private final World world;
    private final List<SystemModule> modules=new ArrayList<>();
    public Engine(World world){this.world=Objects.requireNonNull(world);world.validate();}
    public void register(SystemModule module){modules.add(Objects.requireNonNull(module));}
    private void fire(Phase p){for(SystemModule m:modules)m.tick(world,p);}
    public void advance(int days) {
        if(days<1||days>3660) throw new IllegalArgumentException("单次推进1~3660日");
        for(int i=0;i<days;i++) step(null,0);
        world.validate();
    }
    public record AdvanceResult(int requested,int advanced,String reason){
        public boolean interrupted(){return advanced<requested;}
    }
    /** Stops only for newly urgent issues or new meaningful outcomes; existing issues remain visible. */
    public AdvanceResult advancePlayable(int days,java.util.function.BooleanSupplier cancelled,java.util.function.IntConsumer progress){
        if(days<1||days>3660)throw new IllegalArgumentException("单次推进1~3660日");
        Objects.requireNonNull(cancelled);Objects.requireNonNull(progress);
        boolean pause=world.guide.pauseImportant();
        Set<String> known=pause?PlayGuide.urgentKeys(world):Collections.emptySet();
        int advanced=0;String reason="";
        while(advanced<days){
            if(cancelled.getAsBoolean()){reason="玩家暂停";break;}
            int eventStart=world.events.size();
            step(null,0);advanced++;progress.accept(advanced);
            if(pause){
                Set<String> current=new HashSet<>();
                for(var n:PlayGuide.notices(world))if(n.priority()==PlayGuide.Priority.URGENT){
                    current.add(n.key());if(reason.isEmpty()&&!known.contains(n.key()))reason=n.title();
                }
                known=current;
                if(reason.isEmpty())for(int i=eventStart;i<world.events.size();i++){
                    var e=world.events.get(i);if(PlayGuide.importantEvent(world,e)){reason=e.text();break;}
                }
                if(!reason.isEmpty())break;
            }
        }
        world.validate();return new AdvanceResult(days,advanced,reason);
    }
    public void act(PersonLife.Action action,long target){
        String reason=PersonLife.blocked(world,world.playerId(),action,target);
        if(reason!=null)throw new IllegalArgumentException(reason);
        step(action,target);world.validate();
    }
    public void cooperate(long target){
        PersonLife.Action action=Politics.contactAction(world,world.playerId());
        Politics.contact(world,target);
        step(action,0);world.validate();
    }
    public void seekCare(long person){
        FamilyLife.treat(world,person);step(PersonLife.Action.REST,0);world.validate();
    }
    private void step(PersonLife.Action action,long target){
        LocalDate old=world.date(),now=old.plusDays(1); world.setDate(now);
        for(Person p:world.persons.values()) if(p.age(now)>p.age(old))
            world.log(EventKind.BIRTHDAY,p.id(),p.name()+"迎来"+p.age(now)+"岁生日。");
        FamilyLife.startDay(world,old);
        if(action!=null&&PersonLife.blocked(world,world.playerId(),action,target)!=null){action=PersonLife.Action.REST;target=0;}
        PersonLife.day(world,action,target);
        FamilyLife.day(world);
        Finance.day(world);
        Bureaucracy.day(world);
        Governance.day(world);
        fire(Phase.DAILY);
        if(now.getDayOfWeek()==DayOfWeek.MONDAY){world.log(EventKind.WEEK,0,"新一周开始。");fire(Phase.WEEKLY);}
        if(now.getDayOfMonth()==1) {
            world.log(EventKind.MONTH,0,"月度结算节点："+old.getYear()+"年"+old.getMonthValue()+"月。");PersonLife.month(world);Finance.month(world);FamilyLife.month(world);Economy.month(world);Governance.month(world);Integrity.month(world);Bureaucracy.month(world);Politics.month(world);fire(Phase.MONTHLY);
            if((now.getMonthValue()-1)%3==0){world.log(EventKind.QUARTER,0,"季度结算节点。");fire(Phase.QUARTERLY);}
            if(now.getMonthValue()==1){world.log(EventKind.YEAR,0,"年度结算节点，新的一年开始。");Bureaucracy.year(world,old.getYear());fire(Phase.YEARLY);}
        }
        Bureaucracy.endDay(world);
        FamilyLife.endDay(world);
        Integrity.endDay(world);
        Politics.endDay(world);
        Governance.endDay(world);
    }
}
