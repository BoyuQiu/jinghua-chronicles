package game.jinghua.core;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;
import static game.jinghua.core.World.*;
import static game.jinghua.core.PersonLife.*;

/** Explicit, bounded, versioned file format. No Java object deserialization. */
public final class SaveStore {
    private static final int MAGIC=0x4A485731, MAX=32*1024*1024, MAX_ROWS=500_000, MAX_INFLATED=128*1024*1024;
    private static final Map<Path, Advance> PENDING_ADVANCES = new HashMap<>();
    private final Path dir;
    public SaveStore(Path directory) { dir=directory.toAbsolutePath().normalize(); }
    public Path slotPath(String slot) {
        if(!slot.matches("auto|slot[1-3]")) throw new IllegalArgumentException("存档槽无效");
        return dir.resolve(slot+".jhw");
    }
    public boolean exists(String slot) { return Files.isRegularFile(slotPath(slot)); }
    public World openAuto() throws IOException {
        synchronized (PENDING_ADVANCES) {
            supersedeAdvance();
            return exists("auto") ? load("auto") : null;
        }
    }

    public void save(String slot, World w) throws IOException {
        Path target = slotPath(slot);
        byte[] bytes = encode(w);
        if ("auto".equals(slot)) {
            synchronized (PENDING_ADVANCES) {
                supersedeAdvance();
                write(target, bytes);
            }
        } else {
            write(target, bytes);
        }
    }

    public Advance beginAdvance() {
        synchronized (PENDING_ADVANCES) {
            supersedeAdvance();
            Advance advance = new Advance();
            PENDING_ADVANCES.put(dir, advance);
            return advance;
        }
    }

    private void supersedeAdvance() {
        Advance previous = PENDING_ADVANCES.remove(dir);
        if (previous != null) previous.cancel();
    }

    public final class Advance implements AutoCloseable {
        private final AtomicBoolean cancelled = new AtomicBoolean();

        public void cancel() { cancelled.set(true); }
        public boolean cancelled() { return cancelled.get(); }

        public boolean saveCheckpoint(World world) throws IOException {
            byte[] bytes = encode(world);
            synchronized (PENDING_ADVANCES) {
                if (PENDING_ADVANCES.get(dir) != this) return false;
                write(slotPath("auto"), bytes);
                return true;
            }
        }

        @Override public void close() {
            synchronized (PENDING_ADVANCES) {
                PENDING_ADVANCES.remove(dir, this);
            }
        }
    }

    private void write(Path target, byte[] bytes) throws IOException {
        Files.createDirectories(dir);
        Path tmp=Files.createTempFile(dir,"write-",".tmp");
        try {
            try(FileOutputStream out=new FileOutputStream(tmp.toFile())){out.write(bytes);out.getFD().sync();}
            try{Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    public World load(String slot) throws IOException {
        Path p=slotPath(slot);
        if(Files.size(p)>MAX+20L) throw new IOException("存档过大");
        return decode(Files.readAllBytes(p));
    }
    public static byte[] encode(World w) throws IOException {
        w.validate();
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        try(DataOutputStream d=new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(body)))){
            d.writeLong(w.seed()); d.writeLong(w.date().toEpochDay());d.writeLong(w.playerId());d.writeLong(w.nextId());
            writeCount(d,w.regions.size());for(Region r:w.regions.values()){d.writeLong(r.id());d.writeUTF(r.name());d.writeUTF(r.kind().name());d.writeLong(r.parentId());d.writeLong(r.population());}
            writeCount(d,w.organizations.size());for(Organization o:w.organizations.values()){d.writeLong(o.id());d.writeUTF(o.name());d.writeUTF(o.kind().name());d.writeLong(o.regionId());d.writeLong(o.parentId());}
            writeCount(d,w.positions.size());for(Position p:w.positions.values()){d.writeLong(p.id());d.writeUTF(p.name());d.writeLong(p.organizationId());d.writeLong(p.occupantId());}
            writeCount(d,w.households.size());for(Household h:w.households.values()){d.writeLong(h.id());d.writeUTF(h.name());d.writeLong(h.regionId());}
            writeCount(d,w.persons.size());for(Person p:w.persons.values()){d.writeLong(p.id());d.writeUTF(p.name());d.writeUTF(p.gender());d.writeLong(p.birth().toEpochDay());d.writeLong(p.regionId());d.writeLong(p.householdId());}
            writeCount(d,w.assets.size());for(Asset a:w.assets.values()){d.writeLong(a.id());d.writeUTF(a.name());d.writeUTF(a.ownerKind().name());d.writeLong(a.ownerId());d.writeLong(a.cents());}
            writeCount(d,w.relationships.size());for(Relationship r:w.relationships.values()){d.writeLong(r.id());d.writeLong(r.fromId());d.writeLong(r.toId());d.writeUTF(r.kind());d.writeInt(r.affinity());d.writeInt(r.trust());d.writeLong(r.lastContact().toEpochDay());d.writeInt(r.interactions());}
            writeCount(d,w.events.size());for(Event e:w.events){d.writeLong(e.id());d.writeLong(e.date().toEpochDay());d.writeUTF(e.kind().name());d.writeLong(e.subjectId());d.writeUTF(e.text());}
            writeCount(d,w.profiles.size());
            for(var entry:w.profiles.entrySet()){
                d.writeLong(entry.getKey());Profile p=entry.getValue();
                d.writeUTF(p.education().name());d.writeUTF(p.background().name());d.writeUTF(p.trait().name());d.writeUTF(p.occupation().name());
                for(int v:new int[]{p.knowledge(),p.administration(),p.communication(),p.discipline(),p.resilience(),p.health(),p.energy(),p.stress(),p.mood()})d.writeInt(v);
                for(long v:new long[]{p.workDays(),p.studyDays(),p.exerciseDays(),p.socialDays(),p.familyDays()})d.writeLong(v);
                d.writeUTF(p.lastAction().name());
                writeCount(d,p.career().size());for(Career c:p.career()){d.writeLong(c.since().toEpochDay());d.writeUTF(c.occupation().name());d.writeLong(c.positionId());}
            }
            writeCount(d,w.accounts.size());
            for(Finance.Account a:w.accounts.values()){
                d.writeLong(a.ownerId());d.writeLong(a.cashAssetId());d.writeLong(a.fundAssetId());d.writeLong(a.openingCash());
                d.writeLong(a.loan());d.writeLong(a.arrears());d.writeUTF(a.budget().name());
                d.writeLong(a.accruedIncome());d.writeLong(a.accruedCost());d.writeInt(a.accrualDays());
            }
            writeCount(d,w.journal.size());
            for(Finance.Entry e:w.journal){
                d.writeLong(e.id());d.writeLong(e.date().toEpochDay());d.writeUTF(e.type().name());d.writeLong(e.ownerId());
                d.writeLong(e.cashDelta());d.writeLong(e.fundDelta());d.writeLong(e.loanDelta());d.writeLong(e.arrearsDelta());
                d.writeLong(e.otherOwnerId());d.writeLong(e.otherCashDelta());
            }
            writePersonnel(d,w);
            writeEconomy(d,w);
            writeGovernance(d,w);
            writePolitics(d,w);
            writeIntegrity(d,w);
            writeFamily(d,w);
            d.writeUTF(w.guide.path().name());d.writeBoolean(w.guide.tutorialVisible());d.writeBoolean(w.guide.pauseImportant());d.writeUTF(w.guide.schedule().name());
            if(d.size()>MAX_INFLATED)throw new IOException("世界存档解压数据超过限制");
        }
        byte[] data=body.toByteArray();if(data.length>MAX)throw new IOException("世界存档超过大小限制");
        CRC32 crc=new CRC32();crc.update(data);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(DataOutputStream d=new DataOutputStream(out)){d.writeInt(MAGIC);d.writeInt(World.SCHEMA);d.writeInt(data.length);d.writeLong(crc.getValue());d.write(data);}
        return out.toByteArray();
    }
    private static void writeTask(DataOutputStream d,Bureaucracy.Task t)throws IOException{
        d.writeLong(t.id());d.writeLong(t.positionId());d.writeLong(t.assignee());d.writeLong(t.opened().toEpochDay());d.writeLong(t.due().toEpochDay());
        d.writeUTF(t.title());d.writeInt(t.required());d.writeInt(t.progress());d.writeUTF(t.status().name());
    }
    private static Bureaucracy.Task readTask(DataInputStream d)throws IOException{
        return new Bureaucracy.Task(d.readLong(),d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong()),LocalDate.ofEpochDay(d.readLong()),
            d.readUTF(),d.readInt(),d.readInt(),Bureaucracy.TaskStatus.valueOf(d.readUTF()));
    }
    private static void writePersonnel(DataOutputStream d,World w)throws IOException{
        writeCount(d,w.rules.size());for(Bureaucracy.Rule r:w.rules.values()){
            d.writeLong(r.positionId());d.writeUTF(r.requiredRank().name());d.writeUTF(r.role().name());d.writeUTF(r.minEducation().name());
        }
        writeCount(d,w.cadres.size());for(Bureaucracy.Cadre c:w.cadres.values()){
            d.writeLong(c.personId());d.writeUTF(c.grade().name());d.writeLong(c.serviceDays());d.writeLong(c.positionDays());
            for(int v:new int[]{c.monthDays(),c.monthWorkDays(),c.evaluation(),c.trust(),c.poorMonths(),c.yearScoreSum(),c.yearReviews()})d.writeInt(v);
        }
        writeCount(d,w.tasks.size());for(Bureaucracy.Task t:w.tasks.values())writeTask(d,t);
        writeCount(d,w.taskHistory.size());for(Bureaucracy.Task t:w.taskHistory)writeTask(d,t);
        writeCount(d,w.openings.size());for(Bureaucracy.Opening o:w.openings.values()){
            d.writeLong(o.id());d.writeLong(o.positionId());d.writeLong(o.opened().toEpochDay());d.writeLong(o.deadline().toEpochDay());
            d.writeUTF(o.status().name());d.writeLong(o.recommendedId());d.writeLong(o.winnerId());d.writeInt(o.candidateCount());
            writeCount(d,o.top().size());for(Bureaucracy.Score x:o.top()){
                d.writeLong(x.personId());for(int v:new int[]{x.merit(),x.workRecord(),x.seniority(),x.trust(),x.recommendation(),x.variation(),x.politics()})d.writeInt(v);
            }
        }
        writeCount(d,w.applications.size());for(Bureaucracy.Application a:w.applications.values()){
            d.writeLong(a.id());d.writeLong(a.openingId());d.writeLong(a.personId());d.writeLong(a.submitted().toEpochDay());
            d.writeBoolean(a.decided()!=null);if(a.decided()!=null)d.writeLong(a.decided().toEpochDay());
            d.writeUTF(a.status().name());d.writeInt(a.score());d.writeInt(a.winnerScore());d.writeUTF(a.reason());
        }
        writeCount(d,w.reviews.size());for(Bureaucracy.AnnualReview r:w.reviews){
            d.writeLong(r.id());d.writeLong(r.personId());d.writeInt(r.year());d.writeInt(r.score());d.writeInt(r.months());d.writeUTF(r.rating());
        }
    }
    private static void readPersonnel(DataInputStream d,World w,int version)throws IOException{
        for(int n=count(d);n>0;n--){
            long id=d.readLong();put(w.rules,id,new Bureaucracy.Rule(id,Bureaucracy.Rank.valueOf(d.readUTF()),Bureaucracy.Role.valueOf(d.readUTF()),Education.valueOf(d.readUTF())));
        }
        for(int n=count(d);n>0;n--){
            long id=d.readLong();put(w.cadres,id,new Bureaucracy.Cadre(id,Bureaucracy.Rank.valueOf(d.readUTF()),d.readLong(),d.readLong(),
                d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt()));
        }
        for(int n=count(d);n>0;n--){Bureaucracy.Task t=readTask(d);put(w.tasks,t.positionId(),t);}
        for(int n=count(d);n>0;n--)w.taskHistory.add(readTask(d));
        for(int n=count(d);n>0;n--){
            long id=d.readLong(),post=d.readLong();LocalDate opened=LocalDate.ofEpochDay(d.readLong()),deadline=LocalDate.ofEpochDay(d.readLong());
            Bureaucracy.OpeningStatus status=Bureaucracy.OpeningStatus.valueOf(d.readUTF());
            long recommended=d.readLong(),winner=d.readLong();int candidates=d.readInt();
            List<Bureaucracy.Score> top=new ArrayList<>();
            for(int k=count(d);k>0;k--)top.add(new Bureaucracy.Score(d.readLong(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),version>=7?d.readInt():0));
            put(w.openings,id,new Bureaucracy.Opening(id,post,opened,deadline,status,recommended,winner,candidates,top));
        }
        for(int n=count(d);n>0;n--){
            long id=d.readLong(),opening=d.readLong(),person=d.readLong();LocalDate submitted=LocalDate.ofEpochDay(d.readLong()),decided=d.readBoolean()?LocalDate.ofEpochDay(d.readLong()):null;
            put(w.applications,id,new Bureaucracy.Application(id,opening,person,submitted,decided,Bureaucracy.ApplicationStatus.valueOf(d.readUTF()),d.readInt(),d.readInt(),d.readUTF()));
        }
        for(int n=count(d);n>0;n--)w.reviews.add(new Bureaucracy.AnnualReview(d.readLong(),d.readLong(),d.readInt(),d.readInt(),d.readInt(),d.readUTF()));
    }
    private static void longs(DataOutputStream d,long... values)throws IOException{for(long v:values)d.writeLong(v);}
    private static long[] longs(DataInputStream d,int n)throws IOException{long[] a=new long[n];for(int i=0;i<n;i++)a[i]=d.readLong();return a;}
    private static void writeSnapshot(DataOutputStream d,Economy.Snapshot s)throws IOException{
        d.writeLong(s.regionId());d.writeLong(s.month().toEpochDay());d.writeInt(s.days());
        longs(d,s.population(),s.laborForce(),s.employed(),s.realGdp(),s.nominalGdp(),s.agriculture(),s.industry(),s.services(),s.publicGdp(),s.consumption(),s.tax(),s.dividends());
        d.writeInt(s.price());d.writeInt(s.wage());d.writeInt(s.demand());
    }
    private static Economy.Snapshot readSnapshot(DataInputStream d)throws IOException{
        long id=d.readLong();LocalDate month=LocalDate.ofEpochDay(d.readLong());int days=d.readInt();long[] a=longs(d,12);
        return new Economy.Snapshot(id,month,days,a[0],a[1],a[2],a[3],a[4],a[5],a[6],a[7],a[8],a[9],a[10],a[11],d.readInt(),d.readInt(),d.readInt());
    }
    private static void writeEconomy(DataOutputStream d,World w)throws IOException{
        d.writeLong(w.economyStarted.toEpochDay());
        writeCount(d,w.economicLeaves.size());for(Economy.Leaf l:w.economicLeaves.values()){
            longs(d,l.regionId(),l.laborForce());d.writeInt(l.price());d.writeInt(l.wage());d.writeInt(l.demand());
        }
        writeCount(d,w.producers.size());for(Economy.Producer p:w.producers.values()){
            longs(d,p.id(),p.organizationId(),p.regionId());d.writeUTF(p.name());d.writeUTF(p.sector().name());d.writeUTF(p.ownership().name());
            longs(d,p.normalWorkers(),p.workers());d.writeInt(p.productivity());longs(d,p.capital(),p.cash(),p.debt());
        }
        writeCount(d,w.treasuries.size());for(Economy.Treasury t:w.treasuries.values())longs(d,t.regionId(),t.cash(),t.debt());
        writeCount(d,w.macroLatest.size());for(Economy.Snapshot snapshot:w.macroLatest.values())writeSnapshot(d,snapshot);
        writeCount(d,w.macroHistory.size());for(Economy.Snapshot snapshot:w.macroHistory)writeSnapshot(d,snapshot);
        writeCount(d,w.firmHistory.size());for(Economy.FirmReport f:w.firmHistory){
            longs(d,f.producerId(),f.month().toEpochDay());d.writeInt(f.days());
            longs(d,f.workers(),f.realValue(),f.valueAdded(),f.sales(),f.inputs(),f.wages(),f.businessTax(),f.payrollTax(),f.interest(),f.depreciation(),f.profit(),
                f.dividends(),f.investment(),f.borrowing(),f.repayment(),f.openingCapital(),f.openingCash(),f.openingDebt(),f.closingCapital(),f.closingCash(),f.closingDebt());
        }
        writeCount(d,w.fiscalHistory.size());for(Economy.FiscalReport f:w.fiscalHistory){
            longs(d,f.regionId(),f.month().toEpochDay());d.writeInt(f.days());
            longs(d,f.openingCash(),f.openingDebt(),f.tax(),f.dividends(),f.transferIn(),f.transferOut(),f.operations(),f.investment(),f.interest(),f.borrowing(),f.repayment(),f.closingCash(),f.closingDebt());
        }
    }
    private static void readEconomy(DataInputStream d,World w)throws IOException{
        w.economyStarted=LocalDate.ofEpochDay(d.readLong());
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.economicLeaves,id,new Economy.Leaf(id,d.readLong(),d.readInt(),d.readInt(),d.readInt()));}
        for(int n=count(d);n>0;n--){
            long id=d.readLong(),org=d.readLong(),region=d.readLong();String name=d.readUTF();
            Economy.Sector sector=Economy.Sector.valueOf(d.readUTF());Economy.Ownership ownership=Economy.Ownership.valueOf(d.readUTF());
            put(w.producers,id,new Economy.Producer(id,org,region,name,sector,ownership,d.readLong(),d.readLong(),d.readInt(),d.readLong(),d.readLong(),d.readLong()));
        }
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.treasuries,id,new Economy.Treasury(id,d.readLong(),d.readLong()));}
        for(int n=count(d);n>0;n--){Economy.Snapshot snapshot=readSnapshot(d);put(w.macroLatest,snapshot.regionId(),snapshot);}
        for(int n=count(d);n>0;n--)w.macroHistory.add(readSnapshot(d));
        for(int n=count(d);n>0;n--){
            long id=d.readLong();LocalDate month=LocalDate.ofEpochDay(d.readLong());int days=d.readInt();long[] a=longs(d,21);
            w.firmHistory.add(new Economy.FirmReport(id,month,days,a[0],a[1],a[2],a[3],a[4],a[5],a[6],a[7],a[8],a[9],a[10],a[11],a[12],a[13],a[14],a[15],a[16],a[17],a[18],a[19],a[20]));
        }
        for(int n=count(d);n>0;n--){
            long id=d.readLong();LocalDate month=LocalDate.ofEpochDay(d.readLong());int days=d.readInt();long[] a=longs(d,13);
            w.fiscalHistory.add(new Economy.FiscalReport(id,month,days,a[0],a[1],a[2],a[3],a[4],a[5],a[6],a[7],a[8],a[9],a[10],a[11],a[12]));
        }
    }
    private static void writeSpec(DataOutputStream d,Governance.Spec s)throws IOException{
        d.writeInt(s.scale());d.writeInt(s.service());d.writeInt(s.welfare());d.writeInt(s.infrastructure());d.writeInt(s.industry());
    }
    private static Governance.Spec readSpec(DataInputStream d)throws IOException{return new Governance.Spec(d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt());}
    private static void writeDate(DataOutputStream d,LocalDate date)throws IOException{d.writeBoolean(date!=null);if(date!=null)d.writeLong(date.toEpochDay());}
    private static LocalDate readDate(DataInputStream d)throws IOException{return d.readBoolean()?LocalDate.ofEpochDay(d.readLong()):null;}
    private static void writeGovernance(DataOutputStream d,World w)throws IOException{
        d.writeLong(w.governanceStarted.toEpochDay());d.writeLong(w.governanceFocus);
        writeCount(d,w.governance.size());for(Governance.State q:w.governance.values()){
            d.writeLong(q.regionId());for(int n:new int[]{q.education(),q.health(),q.welfare(),q.infrastructure(),q.business(),q.satisfaction(),q.performance()})d.writeInt(n);
        }
        writeCount(d,w.budgetOrders.size());for(Governance.BudgetOrder q:w.budgetOrders.values()){
            longs(d,q.id(),q.regionId(),q.authorId(),q.submitted().toEpochDay());writeSpec(d,q.spec());d.writeUTF(q.status().name());d.writeLong(q.decidedBy());
            writeDate(d,q.decided());writeDate(d,q.effectiveMonth());d.writeUTF(q.reason());
        }
        writeCount(d,w.projects.size());for(Governance.Project q:w.projects.values()){
            longs(d,q.id(),q.sponsor(),q.target(),q.authorId());d.writeUTF(q.type().name());d.writeLong(q.submitted().toEpochDay());d.writeUTF(q.status().name());
            d.writeLong(q.decidedBy());writeDate(d,q.decided());writeDate(d,q.closed());longs(d,q.cost(),q.funded());
            d.writeInt(q.requiredWork());d.writeInt(q.work());d.writeUTF(q.reason());
        }
        writeCount(d,w.projectFunding.size());for(Governance.Funding q:w.projectFunding)longs(d,q.projectId(),q.regionId(),q.month().toEpochDay(),q.amount());
        writeCount(d,w.governanceSpending.size());for(Governance.Spend q:w.governanceSpending){
            longs(d,q.regionId(),q.month().toEpochDay());d.writeInt(q.days());d.writeLong(q.base());writeSpec(d,q.spec());
            longs(d,q.service(),q.welfare(),q.infrastructure(),q.industry(),q.projectFunding());
        }
        writeCount(d,w.governanceReviews.size());for(Governance.Review q:w.governanceReviews){
            longs(d,q.regionId(),q.month().toEpochDay());d.writeInt(q.days());
            for(int n:new int[]{q.education(),q.health(),q.welfare(),q.infrastructure(),q.business(),q.satisfaction(),q.performance(),q.completed()})d.writeInt(n);
        }
    }
    private static void readGovernance(DataInputStream d,World w)throws IOException{
        w.governanceStarted=LocalDate.ofEpochDay(d.readLong());w.governanceFocus=d.readLong();
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.governance,id,new Governance.State(id,d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt()));}
        for(int n=count(d);n>0;n--){
            long id=d.readLong(),region=d.readLong(),author=d.readLong();LocalDate submitted=LocalDate.ofEpochDay(d.readLong());Governance.Spec spec=readSpec(d);
            put(w.budgetOrders,id,new Governance.BudgetOrder(id,region,author,submitted,spec,Governance.Decision.valueOf(d.readUTF()),d.readLong(),readDate(d),readDate(d),d.readUTF()));
        }
        for(int n=count(d);n>0;n--){
            long id=d.readLong(),sponsor=d.readLong(),target=d.readLong(),author=d.readLong();Governance.ProjectType type=Governance.ProjectType.valueOf(d.readUTF());LocalDate submitted=LocalDate.ofEpochDay(d.readLong());
            put(w.projects,id,new Governance.Project(id,sponsor,target,author,type,submitted,Governance.ProjectStatus.valueOf(d.readUTF()),d.readLong(),readDate(d),readDate(d),
                d.readLong(),d.readLong(),d.readInt(),d.readInt(),d.readUTF()));
        }
        for(int n=count(d);n>0;n--)w.projectFunding.add(new Governance.Funding(d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong()),d.readLong()));
        for(int n=count(d);n>0;n--)w.governanceSpending.add(new Governance.Spend(d.readLong(),LocalDate.ofEpochDay(d.readLong()),d.readInt(),d.readLong(),readSpec(d),
            d.readLong(),d.readLong(),d.readLong(),d.readLong(),d.readLong()));
        for(int n=count(d);n>0;n--)w.governanceReviews.add(new Governance.Review(d.readLong(),LocalDate.ofEpochDay(d.readLong()),d.readInt(),
            d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt()));
    }
    private static void writePolitics(DataOutputStream d,World w)throws IOException{
        d.writeLong(w.politicsStarted.toEpochDay());
        writeCount(d,w.politics.size());for(Politics.Profile p:w.politics.values()){
            d.writeLong(p.personId());writeDate(d,p.joined());d.writeInt(p.reputation());writeDate(d,p.lastContact());
        }
        writeCount(d,w.committees.size());for(Politics.Committee c:w.committees.values()){
            longs(d,c.regionId(),c.appointed().toEpochDay());writeCount(d,c.members().size());for(long id:c.members())d.writeLong(id);
        }
        writeCount(d,w.politicalApplications.size());for(Politics.Application a:w.politicalApplications.values()){
            longs(d,a.id(),a.personId(),a.branch(),a.submitted().toEpochDay(),a.due().toEpochDay());writeDate(d,a.decided());d.writeUTF(a.status().name());d.writeUTF(a.reason());
        }
        writeCount(d,w.politicalTies.size());for(Politics.Tie t:w.politicalTies.values()){
            longs(d,t.id(),t.from(),t.to());d.writeInt(t.trust());d.writeInt(t.cooperation());d.writeInt(t.rivalry());d.writeLong(t.last().toEpochDay());d.writeInt(t.contacts());
        }
        writeCount(d,w.politicalMeetings.size());for(Politics.Meeting m:w.politicalMeetings.values()){
            longs(d,m.id(),m.regionId(),m.proposer());d.writeUTF(m.agenda().name());longs(d,m.opened().toEpochDay(),m.deadline().toEpochDay());writeDate(d,m.closed());d.writeUTF(m.status().name());
            writeCount(d,m.voters().size());for(long id:m.voters())d.writeLong(id);
            writeCount(d,m.ballots().size());for(Politics.Ballot b:m.ballots()){d.writeLong(b.personId());d.writeUTF(b.vote().name());d.writeLong(b.date().toEpochDay());}
        }
    }
    private static void readPolitics(DataInputStream d,World w)throws IOException{
        w.politicsStarted=LocalDate.ofEpochDay(d.readLong());
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.politics,id,new Politics.Profile(id,readDate(d),d.readInt(),readDate(d)));}
        for(int n=count(d);n>0;n--){
            long id=d.readLong();LocalDate date=LocalDate.ofEpochDay(d.readLong());List<Long> members=new ArrayList<>();for(int k=count(d);k>0;k--)members.add(d.readLong());
            put(w.committees,id,new Politics.Committee(id,date,members));
        }
        for(int n=count(d);n>0;n--){
            long id=d.readLong();put(w.politicalApplications,id,new Politics.Application(id,d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong()),LocalDate.ofEpochDay(d.readLong()),readDate(d),Politics.ApplicationStatus.valueOf(d.readUTF()),d.readUTF()));
        }
        for(int n=count(d);n>0;n--){
            long id=d.readLong();put(w.politicalTies,id,new Politics.Tie(id,d.readLong(),d.readLong(),d.readInt(),d.readInt(),d.readInt(),LocalDate.ofEpochDay(d.readLong()),d.readInt()));
        }
        for(int n=count(d);n>0;n--){
            long id=d.readLong(),region=d.readLong(),proposer=d.readLong();Politics.Agenda agenda=Politics.Agenda.valueOf(d.readUTF());
            LocalDate opened=LocalDate.ofEpochDay(d.readLong()),due=LocalDate.ofEpochDay(d.readLong()),closed=readDate(d);Politics.MeetingStatus status=Politics.MeetingStatus.valueOf(d.readUTF());
            List<Long> voters=new ArrayList<>();for(int k=count(d);k>0;k--)voters.add(d.readLong());
            List<Politics.Ballot> ballots=new ArrayList<>();for(int k=count(d);k>0;k--)ballots.add(new Politics.Ballot(d.readLong(),Politics.Vote.valueOf(d.readUTF()),LocalDate.ofEpochDay(d.readLong())));
            put(w.politicalMeetings,id,new Politics.Meeting(id,region,proposer,agenda,opened,due,closed,status,voters,ballots));
        }
    }
    private static void writeIds(DataOutputStream d,List<Long> ids)throws IOException{writeCount(d,ids.size());for(long id:ids)d.writeLong(id);}
    private static List<Long> readIds(DataInputStream d)throws IOException{List<Long> ids=new ArrayList<>();for(int n=count(d);n>0;n--)ids.add(d.readLong());return ids;}
    private static void writeIntegrity(DataOutputStream d,World w)throws IOException{
        d.writeLong(w.integrityStarted.toEpochDay());
        writeCount(d,w.stakes.size());for(Integrity.Stake s:w.stakes.values()){
            longs(d,s.assetId(),s.owner(),s.region());d.writeUTF(s.kind().name());writeDate(d,s.opened());writeDate(d,s.closed());d.writeLong(s.basis());
        }
        writeCount(d,w.stakeMoves.size());for(Integrity.Move m:w.stakeMoves){
            longs(d,m.id(),m.stakeId(),m.date().toEpochDay());d.writeUTF(m.kind().name());longs(d,m.amount(),m.journalId());
        }
        writeCount(d,w.disclosureDuties.size());for(Integrity.Duty a:w.disclosureDuties.values()){
            longs(d,a.personId(),a.positionId());writeDate(d,a.due());d.writeLong(a.declarationId());
        }
        writeCount(d,w.declarations.size());for(Integrity.Declaration a:w.declarations.values()){
            longs(d,a.id(),a.personId(),a.positionId(),a.date().toEpochDay(),a.personalWorth(),a.householdWorth());writeIds(d,a.stakes());
        }
        writeCount(d,w.integrityCases.size());for(Integrity.Case c:w.integrityCases.values()){
            longs(d,c.id(),c.subject(),c.positionId(),c.opened().toEpochDay(),c.deadline().toEpochDay(),c.missedDue().toEpochDay());writeDate(d,c.closed());d.writeUTF(c.status().name());writeIds(d,c.evidence());
            writeDate(d,c.promotionBlockedUntil());d.writeUTF(c.reason());
        }
        writeCount(d,w.referrals.size());for(Integrity.Referral r:w.referrals.values()){
            d.writeLong(r.id());d.writeUTF(r.kind().name());longs(d,r.referenceId(),r.actor(),r.region(),r.opened().toEpochDay(),r.due().toEpochDay());writeDate(d,r.closed());
            d.writeUTF(r.status().name());d.writeLong(r.reviewer());writeIds(d,r.interests());d.writeUTF(r.reason());
        }
    }
    private static void readIntegrity(DataInputStream d,World w)throws IOException{
        w.integrityStarted=LocalDate.ofEpochDay(d.readLong());
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.stakes,id,new Integrity.Stake(id,d.readLong(),d.readLong(),Integrity.VentureKind.valueOf(d.readUTF()),readDate(d),readDate(d),d.readLong()));}
        for(int n=count(d);n>0;n--)w.stakeMoves.add(new Integrity.Move(d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong()),Integrity.MoveKind.valueOf(d.readUTF()),d.readLong(),d.readLong()));
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.disclosureDuties,id,new Integrity.Duty(id,d.readLong(),readDate(d),d.readLong()));}
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.declarations,id,new Integrity.Declaration(id,d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong()),d.readLong(),d.readLong(),readIds(d)));}
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.integrityCases,id,new Integrity.Case(id,d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong()),LocalDate.ofEpochDay(d.readLong()),LocalDate.ofEpochDay(d.readLong()),readDate(d),Integrity.CaseStatus.valueOf(d.readUTF()),readIds(d),readDate(d),d.readUTF()));}
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.referrals,id,new Integrity.Referral(id,Integrity.ReferralKind.valueOf(d.readUTF()),d.readLong(),d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong()),LocalDate.ofEpochDay(d.readLong()),readDate(d),Integrity.ReferralStatus.valueOf(d.readUTF()),d.readLong(),readIds(d),d.readUTF()));}
    }
    private static void writeFamily(DataOutputStream d,World w)throws IOException{
        d.writeLong(w.familyStarted.toEpochDay());
        writeCount(d,w.residences.size());for(FamilyLife.Residence r:w.residences)longs(d,r.person(),r.household(),r.since().toEpochDay());
        writeCount(d,w.unions.size());for(FamilyLife.Union u:w.unions.values()){
            longs(d,u.id(),u.a(),u.b(),u.started().toEpochDay());writeDate(d,u.married());writeDate(d,u.ended());d.writeUTF(u.status().name());
        }
        writeCount(d,w.parentage.size());for(FamilyLife.Parentage p:w.parentage.values())longs(d,p.child(),p.parentA(),p.parentB());
        writeCount(d,w.pregnancies.size());for(FamilyLife.Pregnancy p:w.pregnancies.values())longs(d,p.id(),p.unionId(),p.gestationalParent(),p.otherParent(),p.begun().toEpochDay(),p.due().toEpochDay(),p.child());
        writeCount(d,w.childPlans.size());for(FamilyLife.ChildPlan p:w.childPlans.values()){d.writeLong(p.personId());d.writeUTF(p.track().name());d.writeLong(p.updated().toEpochDay());}
        writeCount(d,w.illnesses.size());for(FamilyLife.Illness i:w.illnesses.values()){
            longs(d,i.id(),i.person(),i.opened().toEpochDay(),i.due().toEpochDay());d.writeInt(i.severity());writeDate(d,i.treated());writeDate(d,i.recovered());
        }
        writeCount(d,w.lifeCosts.size());for(FamilyLife.LifeCost c:w.lifeCosts){longs(d,c.id(),c.owner());d.writeUTF(c.kind().name());longs(d,c.date().toEpochDay(),c.amount(),c.journalId());}
        writeCount(d,w.jobs.size());for(FamilyLife.Job j:w.jobs.values()){
            longs(d,j.id(),j.person());d.writeUTF(j.occupation().name());longs(d,j.submitted().toEpochDay(),j.due().toEpochDay());writeDate(d,j.decided());d.writeUTF(j.status().name());
        }
    }
    private static void readFamily(DataInputStream d,World w)throws IOException{
        w.familyStarted=LocalDate.ofEpochDay(d.readLong());
        for(int n=count(d);n>0;n--)w.residences.add(new FamilyLife.Residence(d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong())));
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.unions,id,new FamilyLife.Union(id,d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong()),readDate(d),readDate(d),FamilyLife.UnionStatus.valueOf(d.readUTF())));}
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.parentage,id,new FamilyLife.Parentage(id,d.readLong(),d.readLong()));}
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.pregnancies,id,new FamilyLife.Pregnancy(id,d.readLong(),d.readLong(),d.readLong(),LocalDate.ofEpochDay(d.readLong()),LocalDate.ofEpochDay(d.readLong()),d.readLong()));}
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.childPlans,id,new FamilyLife.ChildPlan(id,FamilyLife.SchoolTrack.valueOf(d.readUTF()),LocalDate.ofEpochDay(d.readLong())));}
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.illnesses,id,new FamilyLife.Illness(id,d.readLong(),LocalDate.ofEpochDay(d.readLong()),LocalDate.ofEpochDay(d.readLong()),d.readInt(),readDate(d),readDate(d)));}
        for(int n=count(d);n>0;n--)w.lifeCosts.add(new FamilyLife.LifeCost(d.readLong(),d.readLong(),FamilyLife.CostKind.valueOf(d.readUTF()),LocalDate.ofEpochDay(d.readLong()),d.readLong(),d.readLong()));
        for(int n=count(d);n>0;n--){long id=d.readLong();put(w.jobs,id,new FamilyLife.Job(id,d.readLong(),Occupation.valueOf(d.readUTF()),LocalDate.ofEpochDay(d.readLong()),LocalDate.ofEpochDay(d.readLong()),readDate(d),FamilyLife.JobStatus.valueOf(d.readUTF())));}
    }
    private static String rename(String value){
        if(value.equals("景华人民共和国"))return "津兰共和国";
        if(value.equals("景华公民发展党"))return "津兰公民发展党";
        if(value.equals("景华测试世界建立。所有地区、机构、人物均属虚构。"))return "津兰测试世界建立。所有地区、机构、人物均属虚构。";
        return value;
    }
    private static void writeCount(DataOutputStream d,int n)throws IOException{
        if(n<0||n>MAX_ROWS)throw new IOException("实体数超限");d.writeInt(n);
    }
    /** Bounds inflation and rejects unexpected trailing compressed bytes. */
    private static final class BoundedInflater extends InflaterInputStream {
        private long total;
        BoundedInflater(byte[] bytes){super(new ByteArrayInputStream(bytes));}
        @Override public int read(byte[] b,int off,int len)throws IOException{
            int n=super.read(b,off,len);
            if(n>0&&(total+=n)>MAX_INFLATED)throw new IOException("存档解压超过限制");
            if(n<0&&(!inf.finished()||inf.getRemaining()!=0||in.available()!=0))throw new IOException("压缩存档边界错误");
            return n;
        }
    }
    private static int count(DataInputStream d)throws IOException{int n=d.readInt();if(n<0||n>MAX_ROWS)throw new IOException("实体数无效");return n;}
    private static <T> void put(Map<Long,T> map,long id,T obj)throws IOException{if(map.putIfAbsent(id,obj)!=null)throw new IOException("存档存在重复ID");}
    public static World decode(byte[] file)throws IOException{
        if(file.length>MAX+20L)throw new IOException("存档过大");
        try(DataInputStream head=new DataInputStream(new ByteArrayInputStream(file))){
            if(head.readInt()!=MAGIC)throw new IOException("不是景华纪事存档");
            int version=head.readInt();if(version<1||version>World.SCHEMA)throw new IOException("存档版本 "+version+" 暂不支持");
            int len=head.readInt();long expected=head.readLong();
            if(len<0||len>MAX||len!=head.available())throw new IOException("存档长度异常");
            byte[] data=new byte[len];head.readFully(data);
            CRC32 crc=new CRC32();crc.update(data);if(crc.getValue()!=expected)throw new IOException("存档校验失败");
            try(DataInputStream d=new DataInputStream(new BufferedInputStream(version>=11?new BoundedInflater(data):new ByteArrayInputStream(data)))){
                World w=new World(d.readLong(),LocalDate.ofEpochDay(d.readLong()));
                w.setPlayer(d.readLong());w.restoreNextId(d.readLong());
                for(int n=count(d);n>0;n--){long id=d.readLong();put(w.regions,id,new Region(id,rename(d.readUTF()),RegionKind.valueOf(d.readUTF()),d.readLong(),d.readLong()));}
                for(int n=count(d);n>0;n--){long id=d.readLong();put(w.organizations,id,new Organization(id,rename(d.readUTF()),OrgKind.valueOf(d.readUTF()),d.readLong(),d.readLong()));}
                for(int n=count(d);n>0;n--){long id=d.readLong();put(w.positions,id,new Position(id,d.readUTF(),d.readLong(),d.readLong()));}
                for(int n=count(d);n>0;n--){long id=d.readLong();put(w.households,id,new Household(id,d.readUTF(),d.readLong()));}
                for(int n=count(d);n>0;n--){long id=d.readLong();put(w.persons,id,new Person(id,d.readUTF(),d.readUTF(),LocalDate.ofEpochDay(d.readLong()),d.readLong(),d.readLong()));}
                for(int n=count(d);n>0;n--){long id=d.readLong();put(w.assets,id,new Asset(id,d.readUTF(),OwnerKind.valueOf(d.readUTF()),d.readLong(),d.readLong()));}
                for(int n=count(d);n>0;n--){long id=d.readLong();put(w.relationships,id,new Relationship(id,d.readLong(),d.readLong(),d.readUTF(),d.readInt(),d.readInt(),version==1?w.date():LocalDate.ofEpochDay(d.readLong()),version==1?0:d.readInt()));}
                for(int n=count(d);n>0;n--)w.events.add(new Event(d.readLong(),LocalDate.ofEpochDay(d.readLong()),EventKind.valueOf(d.readUTF()),d.readLong(),rename(d.readUTF())));
                if(version==1)PersonLife.initialize(w,null);
                else for(int n=count(d);n>0;n--){
                    long id=d.readLong();Education ed=Education.valueOf(d.readUTF());Background bg=Background.valueOf(d.readUTF());Trait tr=Trait.valueOf(d.readUTF());Occupation oc=Occupation.valueOf(d.readUTF());
                    int[] a=new int[9];for(int i=0;i<a.length;i++)a[i]=d.readInt();
                    long[] b=new long[5];for(int i=0;i<b.length;i++)b[i]=d.readLong();
                    Action act=Action.valueOf(d.readUTF());
                    List<Career> career=new ArrayList<>();
                    for(int m=count(d);m>0;m--)career.add(new Career(LocalDate.ofEpochDay(d.readLong()),Occupation.valueOf(d.readUTF()),d.readLong()));
                    put(w.profiles,id,new Profile(ed,bg,tr,oc,a[0],a[1],a[2],a[3],a[4],a[5],a[6],a[7],a[8],b[0],b[1],b[2],b[3],b[4],act,career));
                }
                if(version<3)Finance.initialize(w);
                else {
                    for(int n=count(d);n>0;n--){
                        long id=d.readLong();put(w.accounts,id,new Finance.Account(id,d.readLong(),d.readLong(),d.readLong(),d.readLong(),d.readLong(),
                                Finance.Budget.valueOf(d.readUTF()),d.readLong(),d.readLong(),d.readInt()));
                    }
                    for(int n=count(d);n>0;n--)w.journal.add(new Finance.Entry(d.readLong(),LocalDate.ofEpochDay(d.readLong()),
                            Finance.Type.valueOf(d.readUTF()),d.readLong(),d.readLong(),d.readLong(),d.readLong(),d.readLong(),d.readLong(),d.readLong()));
                }
                if(version<4)Bureaucracy.initialize(w);else readPersonnel(d,w,version);
                if(version<5)Economy.initialize(w);else readEconomy(d,w);
                if(version<6)Governance.initialize(w);else readGovernance(d,w);
                if(version<7)Politics.initialize(w);else readPolitics(d,w);
                if(version<8)Integrity.initialize(w);else readIntegrity(d,w);
                if(version<9)FamilyLife.initialize(w);else readFamily(d,w);
                if(version>=10)w.guide=new PlayGuide.Settings(PlayGuide.Path.valueOf(d.readUTF()),d.readBoolean(),d.readBoolean());
                if(version>=11)PlayGuide.schedule(w,PlayGuide.Schedule.valueOf(d.readUTF()));
                if(d.read()!=-1)throw new IOException("存档包含未识别数据");
                w.validate();return w;
            }
        }catch(RuntimeException e){throw new IOException("存档数据无效",e);}
    }
}
