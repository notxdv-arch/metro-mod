package th.metro.core;

import java.util.*;

/**
 * The whole metropolis as a pure simulation (no Minecraft types). One call to {@link #stepMonth()}
 * advances one in-game month. Everything the player sees is derived from the state held here.
 *
 * Causal chain for policies (the "real effects" rule):
 *   policy level -> money leaves the department budget -> construction progress -> finished
 *   buildings -> capacity (housing, food, jobs, care...) -> economy/society metrics -> citizens.
 * If the department budget is empty the policy is suspended and nothing happens.
 */
public final class CitySim {
    public static final int MAX_STAGE = 5;

    public final SimConfig cfg;
    public final PolicyRegistry reg;
    private final Random rng;

    // ---- time / stage ----
    public int month;
    public int stage = 1;

    // ---- finance ----
    public double reserves, revenue, spending, gdp, priceLevel = 1.0, inflation, taxRate, monthlyBudget;
    public double debt;
    public final EnumMap<Dept, Double> share = new EnumMap<>(Dept.class);
    public final EnumMap<Dept, Double> budget = new EnumMap<>(Dept.class);
    public final EnumMap<Dept, Double> performance = new EnumMap<>(Dept.class);
    public double upgradeFund;

    // ---- city ----
    public final List<Building> buildings = new ArrayList<>();
    public final EnumMap<BuildingType, Double> buildProgress = new EnumMap<>(BuildingType.class);
    private int nextBuildingId = 1;
    public double condition = 90;                      // infrastructure condition 0..100
    public final EnumMap<Cap, Double> caps = new EnumMap<>(Cap.class);

    // ---- people & society ----
    public double pop, employmentRate = 1, satisfaction = 70, health = 70, education = 50, safety = 70, trust = 60;
    public double pollution = 20, corruption = 0.12, inequality = 0.40, poverty = 0.15;
    public double foodStock, foodProd, foodShortage, energyReserve, energyRatio = 1, industrialOut;
    public int monthsNoShortage, unrestMonths;
    public double techBonus, corruptionShock;
    public double lastImportCost, lastTradeIncome;
    public double gdpPrev, growth;

    // ---- policies ----
    public final Map<String, Integer> level = new LinkedHashMap<>();
    public final Set<String> suspended = new LinkedHashSet<>();
    public final EnumMap<Mod, Double> mods = new EnumMap<>(Mod.class);
    private final List<double[]> temps = new ArrayList<>(); // {modOrdinal, value, monthsLeft}

    // ---- events / plan / log ----
    public final List<GameEvent> events = new ArrayList<>();
    public FiveYearPlan plan;
    public final Deque<String> log = new ArrayDeque<>();

    // ---- citizens (sampled) ----
    public final List<Citizen> sample = new ArrayList<>();

    public CitySim(SimConfig cfg, PolicyRegistry reg) {
        this.cfg = cfg;
        this.reg = reg;
        this.rng = new Random(cfg.seed);
        this.taxRate = cfg.taxRate;
        this.monthlyBudget = cfg.monthlyBudget;
        this.reserves = cfg.startReserves;
        this.pop = cfg.startPop;
        double[] def = {0.18, 0.06, 0.16, 0.12, 0.04, 0.10, 0.12, 0.12, 0.10};
        for (Dept d : Dept.values()) {
            share.put(d, def[d.ordinal()]);
            budget.put(d, 0.0);
            performance.put(d, 50.0);
        }
        seedCity();
        computeCaps();
        foodStock = pop * 0.8;
        for (int i = 0; i < cfg.sampleSize; i++) sample.add(new Citizen(i, rng));
        rebalanceSample();
        log("Metropolitan Administration established. Stage 1: " + Stages.NAMES[0]);
    }

    /** Private constructor path for loading a save (no seeding). */
    private CitySim(SimConfig cfg, PolicyRegistry reg, boolean blank) {
        this.cfg = cfg;
        this.reg = reg;
        this.rng = new Random(cfg.seed);
        for (Dept d : Dept.values()) {
            share.put(d, 1.0 / 9);
            budget.put(d, 0.0);
            performance.put(d, 50.0);
        }
    }

    private void seedCity() {
        for (Dept d : Dept.values()) addBuilding(BuildingType.HQ, 1, d);
        Object[][] start = {
                {BuildingType.PUBLIC_HOUSING, 10}, {BuildingType.COOP_FARM, 9}, {BuildingType.GRAIN_STORE, 1},
                {BuildingType.FACTORY, 3}, {BuildingType.COAL_PLANT, 2}, {BuildingType.WATER_PLANT, 1},
                {BuildingType.HOSPITAL, 1}, {BuildingType.SCHOOL, 1}, {BuildingType.POLICE_STATION, 1},
                {BuildingType.FIRE_STATION, 1}, {BuildingType.COURTHOUSE, 1}, {BuildingType.MARKET, 1},
                {BuildingType.PARK, 1}, {BuildingType.TRANSIT_STATION, 1}};
        for (Object[] s : start) for (int i = 0; i < (Integer) s[1]; i++) addBuilding((BuildingType) s[0], 1, null);
    }

    private Building addBuilding(BuildingType t, int tier, Dept hq) {
        Building b = new Building(nextBuildingId++, t, tier, t == BuildingType.HQ || cfg.autoPlace, hq);
        buildings.add(b);
        return b;
    }

    // ===================================================================================
    //  Player actions
    // ===================================================================================

    /** Set a policy level 0..3. Returns false if locked by development stage or invalid. */
    public boolean setPolicy(String id, int lvl) {
        PolicyDef p = reg.get(id);
        if (p == null || lvl < 0 || lvl > PolicyDef.MAX_LEVEL) return false;
        if (lvl > 0 && stage < p.minStage()) return false;
        if (lvl == 0) level.remove(id); else level.put(id, lvl);
        return true;
    }

    public int policyLevel(String id) {
        return level.getOrDefault(id, 0);
    }

    /** Set one department's share of the monthly budget; the others are rescaled to keep the total at 100%. */
    public void setShare(Dept d, double v) {
        v = Math.max(0, Math.min(1, v));
        double others = 1.0 - share.get(d);
        for (Dept o : Dept.values()) {
            if (o == d) continue;
            double cur = share.get(o);
            share.put(o, others > 1e-9 ? cur / others * (1 - v) : (1 - v) / 8.0);
        }
        share.put(d, v);
    }

    public void setTaxRate(double r) {
        taxRate = Math.max(0.05, Math.min(0.5, r));
    }

    public void setMonthlyBudget(double b) {
        monthlyBudget = Math.max(0, b);
    }

    public boolean canAdvance() {
        if (stage >= MAX_STAGE) return false;
        for (Stages.Req r : Stages.requirementsFrom(stage)) if (!r.met(this)) return false;
        return true;
    }

    /** Advance to the next stage. Existing buildings become obsolete and get retrofitted over time. */
    public boolean advanceStage() {
        if (!canAdvance()) return false;
        stage++;
        log("STAGE " + stage + ": " + Stages.NAMES[stage - 1] + " - " + Stages.LOOK[stage - 1]);
        return true;
    }

    public FiveYearPlan createPlan(double popT, double gdpT, double empT, double satT, int stageT) {
        plan = new FiveYearPlan(month, popT, gdpT, empT, satT, stageT);
        log("Five-year plan launched: pop " + (int) popT + ", GDP " + (int) gdpT + ", stage " + stageT);
        return plan;
    }

    public boolean respondToEvent(int eventIndex, int optionIndex) {
        if (eventIndex < 0 || eventIndex >= events.size()) return false;
        GameEvent e = events.get(eventIndex);
        List<GameEvent.Option> opts = GameEvent.options(e.type);
        if (e.resolved || optionIndex < 0 || optionIndex >= opts.size()) return false;
        GameEvent.Option o = opts.get(optionIndex);
        double cost = o.cost() * priceLevel;
        if (reserves < cost) return false;
        reserves -= cost;
        spending += cost;
        o.effect().accept(this);
        e.resolved = true;
        e.chosen = optionIndex;
        log("Event '" + e.type.title + "': " + o.label());
        return true;
    }

    /** The world layer calls this once a funded/retrofitted building physically exists. */
    public void confirmPlaced(int buildingId, long pos) {
        for (Building b : buildings) {
            if (b.id == buildingId) {
                b.placed = true;
                b.pos = pos;
                return;
            }
        }
    }

    public List<Building> pendingPlacement() {
        List<Building> out = new ArrayList<>();
        for (Building b : buildings) if (!b.placed) out.add(b);
        return out;
    }

    // ===================================================================================
    //  Queries
    // ===================================================================================

    public double mod(Mod m) {
        return mods.getOrDefault(m, 0.0);
    }

    public double cap(Cap c) {
        return caps.getOrDefault(c, 0.0);
    }

    public int count(BuildingType t) {
        int n = 0;
        for (Building b : buildings) if (b.type == t && b.placed) n++;
        return n;
    }

    public double housingCapacity() {
        return cap(Cap.HOUSING);
    }

    public double homelessRate() {
        return pop <= 0 ? 0 : Math.max(0, pop - cap(Cap.HOUSING)) / pop;
    }

    public double congestion() {
        return 1 - commuteQuality();
    }

    public double commuteQuality() {
        return Math.min(1, cap(Cap.TRANSIT) / Math.max(pop, 1) * (1 + mod(Mod.TRANSIT) * 3));
    }

    public double diplomaticRep() {
        return clamp(40 + mod(Mod.TRADE) * 150 + (stage - 1) * 3, 0, 100);
    }

    public double renewableShare() {
        double ren = 0, tot = 0;
        for (Building b : buildings) {
            if (!b.placed) continue;
            double e = b.type.cap(Cap.ENERGY_OUT) * tierMult(b);
            tot += e;
            if (b.type == BuildingType.SOLAR_PLANT || b.type == BuildingType.WIND_FARM) ren += e;
        }
        return tot <= 0 ? 0 : ren / tot;
    }

    public double financialStability() {
        return 100 * clamp(1 - debt / (gdp * 6 + 1), 0, 1) * (1 - corruption);
    }

    public double environmentalQuality() {
        return 100 - pollution;
    }

    public double infrastructureCondition() {
        return condition;
    }

    private static double tierMult(Building b) {
        return 1 + 0.2 * (b.tier - 1);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public void addTemp(Mod m, double v) {
        temps.add(new double[]{m.ordinal(), v, 12});
    }

    public void log(String s) {
        log.addFirst("[M" + month + "] " + s);
        while (log.size() > 200) log.removeLast();
    }

    // ===================================================================================
    //  The monthly step
    // ===================================================================================

    public void stepMonth() {
        month++;
        gdpPrev = gdp;

        // 1. appropriation: the monthly budget is drawn from reserves (may go into debt) and split by share
        double pool = monthlyBudget;
        reserves -= pool;
        for (Dept d : Dept.values()) budget.merge(d, pool * share.get(d), Double::sum);

        // 2. mandatory maintenance (Public Works pays first, before any policy)
        double need = 0;
        for (Building b : buildings) if (b.placed) need += Math.max(b.type.cost, 4000) * 0.004 * b.tier;
        need *= clamp(1 + mod(Mod.MAINTENANCE), 0.4, 2) * priceLevel;
        double paid = Math.min(need, budget.get(Dept.PUBLIC_WORKS));
        budget.merge(Dept.PUBLIC_WORKS, -paid, Double::sum);
        double ratio = need > 0 ? paid / need : 1;
        condition = clamp(condition + (ratio >= 0.999 ? 1.2 : -(1 - ratio) * 6), 15, 100);

        // 3. policies: pay, apply modifiers, fund construction
        applyPolicies();

        // 4. construction completes; retrofits to the current stage's tier
        completeConstruction();
        runUpgrades();

        // 5. economy and society
        computeCaps();
        runEconomy();
        runSociety();
        runPopulation();
        updateCitizens();

        // 6. consequences and bookkeeping
        rollEvents();
        tickEventsAndTemps();
        runPlan();
        updatePerformance();
        returnExcessBudget();
        if (month % 3 == 0) rebalanceSample();
    }

    private void applyPolicies() {
        mods.clear();
        suspended.clear();
        for (PolicyDef p : reg.all()) {
            int lvl = policyLevel(p.id());
            if (lvl <= 0) continue;
            if (stage < p.minStage()) { suspended.add(p.id()); continue; }
            // construction money is only spent on things the city can still use
            double skipped = 0;
            for (Map.Entry<BuildingType, Double> e : p.build().entrySet()) {
                if (e.getKey().minStage > stage || saturated(e.getKey())) skipped += e.getValue();
            }
            double full = p.costPerLevel() * lvl * priceLevel;
            double cost = full * (1 - Math.min(1, skipped));
            double b = budget.get(p.dept());
            if (b < cost) {
                suspended.add(p.id());
                continue;
            }
            budget.put(p.dept(), b - cost);
            for (Map.Entry<BuildingType, Double> e : p.build().entrySet()) {
                if (e.getKey().minStage > stage || saturated(e.getKey())) continue;
                buildProgress.merge(e.getKey(), full * e.getValue(), Double::sum);
            }
            for (Map.Entry<Mod, Double> e : p.mods().entrySet()) mods.merge(e.getKey(), e.getValue() * lvl, Double::sum);
        }
        for (double[] t : temps) mods.merge(Mod.values()[(int) t[0]], t[1], Double::sum);
        // consequences of poor management feed back as modifiers
        if (unrestMonths >= 3) mods.merge(Mod.PRODUCTIVITY, -0.15, Double::sum);
        if (debt > gdp * 4) mods.merge(Mod.PRODUCTIVITY, -0.08, Double::sum);
        for (GameEvent e : events) {
            if (e.resolved) continue;
            switch (e.type) {
                case RECESSION -> mods.merge(Mod.PRODUCTIVITY, -0.10, Double::sum);
                case LABOR_SHORTAGE -> mods.merge(Mod.PRODUCTIVITY, -0.03, Double::sum);
                case HOUSING_CRISIS, FOOD_SHORTAGE -> mods.merge(Mod.SATISFACTION, -0.02, Double::sum);
                case POLLUTION_CRISIS -> mods.merge(Mod.HEALTH, -0.03, Double::sum);
                case HEALTH_EMERGENCY -> mods.merge(Mod.HEALTH, -0.06, Double::sum);
                default -> {}
            }
        }
    }

    /** True when the city already has comfortably more of this capacity than it needs. */
    public boolean saturated(BuildingType t) {
        double p = Math.max(pop, 1), labor = pop * 0.62 * 0.85;
        return switch (t) {
            case PUBLIC_HOUSING, APARTMENT_TOWER -> cap(Cap.HOUSING) > p * 1.4;
            case COOP_FARM, GREENHOUSE -> cap(Cap.FOOD) * (1 + mod(Mod.FARM_YIELD)) > p * 1.5;
            case GRAIN_STORE -> cap(Cap.STORAGE) > p * 3;
            case FACTORY -> cap(Cap.JOBS) > labor * 1.5;
            case MARKET -> cap(Cap.DISTRIB) > p * 2;
            case HOSPITAL -> cap(Cap.HEALTH) > p * 1.5;
            case SCHOOL, UNIVERSITY -> cap(Cap.EDU) > p * 1.5;
            case POLICE_STATION, FIRE_STATION -> cap(Cap.SAFETY) > p * 1.5;
            case COURTHOUSE, REHAB_CENTER -> cap(Cap.JUSTICE) > p * 1.5;
            case TRANSIT_STATION -> cap(Cap.TRANSIT) > p * 2;
            case WATER_PLANT -> cap(Cap.WATER) > p * 1.5;
            case COAL_PLANT, SOLAR_PLANT, WIND_FARM -> cap(Cap.ENERGY_OUT) > (p * 0.1 + cap(Cap.ENERGY_USE)) * 1.5;
            case RECYCLING_CENTER, PARK -> pollution < 10;
            case DISASTER_CENTER -> cap(Cap.RESILIENCE) > 0.6;
            case DATA_CENTER -> count(BuildingType.DATA_CENTER) >= 3;
            default -> false;
        };
    }

    private void completeConstruction() {
        for (BuildingType t : new ArrayList<>(buildProgress.keySet())) {
            double c = t.cost * priceLevel;
            int made = 0;
            while (buildProgress.get(t) >= c && made < 3) {
                buildProgress.merge(t, -c, Double::sum);
                Building b = addBuilding(t, stage, null);
                made++;
                log("Construction complete: " + t.name() + (b.placed ? "" : " (awaiting placement)"));
            }
        }
    }

    private void runUpgrades() {
        double inflow = budget.get(Dept.PUBLIC_WORKS) * cfg.upgradePriority;
        boolean any = false;
        for (Building b : buildings) if (b.tier < stage && b.placed) { any = true; break; }
        if (!any) {
            upgradeFund = 0;
            return;
        }
        budget.merge(Dept.PUBLIC_WORKS, -inflow, Double::sum);
        upgradeFund += inflow;
        int done = 0;
        for (Building b : buildings) {
            if (done >= 3) break;
            if (b.tier >= stage || !b.placed) continue;
            double c = Math.max(b.type.cost, 4000) * 0.5 * priceLevel;
            if (upgradeFund < c) break;
            upgradeFund -= c;
            b.tier = stage;
            b.placed = cfg.autoPlace; // demolished and awaiting rebuild at the new tier
            done++;
            log("Retrofit to tier " + stage + ": " + b.type.name() + " #" + b.id);
        }
    }

    private void computeCaps() {
        caps.clear();
        double cf = 0.6 + 0.4 * condition / 100.0;
        for (Building b : buildings) {
            if (!b.placed) continue;
            for (Cap c : Cap.values()) {
                double v = b.type.cap(c);
                if (v == 0) continue;
                double m = tierMult(b) * (c == Cap.HOUSING || c == Cap.ENERGY_USE || c == Cap.POLLUTION ? 1 : cf);
                if (c == Cap.ENERGY_USE) m = tierMult(b);
                caps.merge(c, v * m, Double::sum);
            }
        }
    }

    private void runEconomy() {
        double p = Math.max(pop, 1);
        double labor = pop * 0.62 * 0.85;
        double jobs = cap(Cap.JOBS);
        double filled = Math.min(labor, jobs);
        employmentRate = labor > 0 ? filled / labor : 1;
        double util = jobs > 0 ? filled / jobs : 0;

        // energy with a reserve buffer
        double demand = pop * 0.1 + cap(Cap.ENERGY_USE);
        double supply = cap(Cap.ENERGY_OUT) * (1 + mod(Mod.ENERGY_EFF));
        double r = energyReserve + supply - demand;
        if (r < 0) {
            energyRatio = demand > 0 ? clamp((supply + energyReserve) / demand, 0, 1) : 1;
            energyReserve = 0;
        } else {
            energyRatio = 1;
            energyReserve = Math.min(r, demand * 3);
        }
        double waterCov = Math.min(1, cap(Cap.WATER) / p);

        double efficiency = energyRatio * (0.6 + 0.4 * waterCov) * (0.7 + 0.3 * util)
                * clamp(1 + mod(Mod.PRODUCTIVITY), 0.3, 2);
        industrialOut = cap(Cap.OUTPUT) * efficiency * clamp(1 + mod(Mod.FACTORY_OUTPUT), 0.3, 3);

        // food
        foodProd = cap(Cap.FOOD) * (0.7 + 0.3 * waterCov) * clamp(1 + mod(Mod.FARM_YIELD), 0.3, 3)
                * (0.95 + 0.10 * rng.nextDouble());
        double need = pop;
        double avail = foodStock + foodProd;
        double deficit = need - avail;
        lastImportCost = 0;
        if (deficit > 0) {
            double imp = Math.min(deficit, pop * 0.04 * (1 + mod(Mod.TRADE) * 6));
            lastImportCost = imp * 3 * priceLevel;
            avail += imp;
            deficit -= imp;
        }
        if (deficit > 0) {
            foodShortage = deficit / need;
            foodStock = 0;
        } else {
            foodShortage = 0;
            foodStock = Math.min(cap(Cap.STORAGE) + pop * 0.5, avail - need);
        }
        monthsNoShortage = foodShortage > 0.01 ? 0 : monthsNoShortage + 1;

        // value, trade, tax
        double prod = 1 + 0.25 * (stage - 1) + techBonus + mod(Mod.PRODUCTIVITY);
        lastTradeIncome = Math.max(0, mod(Mod.TRADE)) * (industrialOut * 10 + Math.max(0, foodProd - pop) * 3) * priceLevel;
        double taxEff = clamp(taxRate + mod(Mod.TAX_RATE), 0.05, 0.6);
        gdp = filled * 200 * Math.max(0.3, prod) * priceLevel * (0.6 + 0.4 * efficiency)
                + industrialOut * 10 * priceLevel + lastTradeIncome;
        gdp *= 1 - Math.max(0, taxEff - 0.30) * 0.8;
        revenue = gdp * taxEff * (1 - corruption);
        reserves += revenue - lastImportCost;
        growth = gdpPrev > 0 ? (gdp - gdpPrev) / gdpPrev : 0;

        // debt and inflation
        if (reserves < 0) reserves += reserves * 0.004; // interest compounds the negative balance
        debt = Math.max(0, -reserves);
        double deficitSpend = Math.max(0, pool() - revenue);
        inflation = clamp(0.002 + 0.03 * foodShortage + 0.02 * deficitSpend / Math.max(revenue, 1)
                + (energyRatio < 0.9 ? 0.005 : 0) - mod(Mod.INFLATION), -0.002, 0.06);
        priceLevel *= 1 + inflation;
    }

    private double pool() {
        return monthlyBudget;
    }

    private void runSociety() {
        double p = Math.max(pop, 1);
        double unemployment = 1 - employmentRate;
        double waterCov = Math.min(1, cap(Cap.WATER) / p);

        double healthT = 40 + 35 * Math.min(1, cap(Cap.HEALTH) / p) + 10 * waterCov + mod(Mod.HEALTH) * 100
                - pollution * 0.35 - foodShortage * 60;
        health = clamp(health + (healthT - health) * 0.25, 0, 100);

        double eduT = 20 + 60 * Math.min(1, cap(Cap.EDU) / p) + mod(Mod.EDUCATION) * 100;
        education = clamp(education + (eduT - education) * 0.15, 0, 100);

        double safeT = 25 + 55 * Math.min(1, cap(Cap.SAFETY) / p) + mod(Mod.SAFETY) * 100
                - 30 * unemployment - 20 * Math.max(0, inequality - 0.3) - (unrestMonths >= 3 ? 10 : 0);
        safety = clamp(safety + (safeT - safety) * 0.2, 0, 100);

        double corrT = clamp(0.20 + mod(Mod.CORRUPTION) + corruptionShock - 0.01 * cap(Cap.ADMIN), 0.01, 0.45);
        corruption += (corrT - corruption) * 0.1;
        corruptionShock *= 0.95;

        double trustT = 25 + 50 * Math.min(1, cap(Cap.JUSTICE) / p) + mod(Mod.TRUST) * 100 - corruption * 80;
        trust = clamp(trust + (trustT - trust) * 0.15, 0, 100);

        double ineqT = clamp(0.40 + 0.25 * unemployment + mod(Mod.INEQUALITY), 0.2, 0.7);
        inequality += (ineqT - inequality) * 0.1;
        double povT = clamp(0.10 + 0.5 * unemployment + 0.5 * Math.max(0, inequality - 0.3)
                + 0.2 * homelessRate() + mod(Mod.POVERTY), 0.02, 0.8);
        poverty += (povT - poverty) * 0.15;

        double pollT = cap(Cap.POLLUTION) * clamp(1 + mod(Mod.POLLUTION), 0.2, 3)
                + pop * 0.004 * clamp(1 + mod(Mod.WASTE), 0.1, 3)
                - cap(Cap.RECYCLING) * 1.5 - cap(Cap.GREEN) * 1.0;
        pollution = clamp(pollution + (clamp(pollT, 0, 100) - pollution) * 0.2, 0, 100);

        double housingS = 100 * clamp(1 - homelessRate() * 4, 0, 1);
        double foodS = 100 * clamp(1 - foodShortage * 3, 0, 1);
        double jobS = 100 * clamp(1 - unemployment * 2.5, 0, 1);
        double equalS = 100 * clamp((0.6 - inequality) / 0.35, 0, 1);
        double goodsS = 100 * Math.min(1, cap(Cap.DISTRIB) / p);
        double taxEff = clamp(taxRate + mod(Mod.TAX_RATE), 0.05, 0.6);
        double satT = 0.17 * housingS + 0.17 * foodS + 0.14 * jobS + 0.11 * health + 0.06 * education
                + 0.08 * safety + 0.06 * 100 * commuteQuality() + 0.06 * (100 - pollution)
                + 0.08 * equalS + 0.07 * goodsS
                + mod(Mod.SATISFACTION) * 100
                - (taxEff - 0.25) * 40 - Math.min(20, inflation * 600)
                - Math.max(0, corruption - 0.08) * 60 - (energyRatio < 1 ? (1 - energyRatio) * 25 : 0);
        satisfaction = clamp(satisfaction + (satT - satisfaction) * 0.2, 0, 100);
        unrestMonths = satisfaction < 25 ? unrestMonths + 1 : Math.max(0, unrestMonths - 1);
    }

    private void runPopulation() {
        double housing = cap(Cap.HOUSING);
        double births = pop * 0.003 * (1 + mod(Mod.BIRTHS));
        double deaths = pop * 0.002 * (1 + (70 - health) / 150.0);
        double imm = 0;
        double labor = pop * 0.62 * 0.85;
        double jobFactor = (employmentRate >= 0.95 && cap(Cap.JOBS) > labor * 1.02) ? 1.0 : 0.25;
        if (satisfaction > 50 && housing > pop) {
            imm = pop * 0.015 * clamp((satisfaction - 50) / 50.0, 0, 1) * (1 + mod(Mod.ATTRACT)) * jobFactor;
        }
        double emi = satisfaction < 40 ? pop * 0.01 * (40 - satisfaction) / 40.0 : 0;
        double next = pop + births - deaths + imm - emi;
        next = Math.min(next, Math.max(pop, housing * 1.1));
        pop = Math.max(100, next);
    }

    // ---- sampled citizens: updated in slices, not every citizen every month ----

    private void rebalanceSample() {
        List<Building> homes = new ArrayList<>(), works = new ArrayList<>();
        double homeTotal = 0, workTotal = 0;
        for (Building b : buildings) {
            if (!b.placed) continue;
            if (b.type.cap(Cap.HOUSING) > 0) { homes.add(b); homeTotal += b.type.cap(Cap.HOUSING) * tierMult(b); }
            if (b.type.cap(Cap.JOBS) > 0) { works.add(b); workTotal += b.type.cap(Cap.JOBS) * tierMult(b); }
        }
        double housedShare = pop > 0 ? Math.min(1, housingCapacity() / pop) : 1;
        for (Citizen c : sample) {
            boolean housed = rng.nextDouble() < housedShare;
            c.residence = housed && !homes.isEmpty() ? pick(homes, homeTotal, true).id : -1;
            boolean working = c.age == Citizen.Age.ADULT && rng.nextDouble() < employmentRate && !works.isEmpty();
            c.employed = working;
            if (working) {
                Building w = pick(works, workTotal, false);
                c.workplace = w.id;
                c.occupation = Citizen.occupationFor(w.type);
                c.income = 200 * (1 + 0.1 * (stage - 1)) * priceLevel * (0.8 + 0.1 * c.educationLevel);
            } else {
                c.workplace = -1;
                c.occupation = c.age == Citizen.Age.CHILD ? "Student" : (c.age == Citizen.Age.ELDER ? "Retired" : "Unemployed");
                c.income = c.age == Citizen.Age.ELDER || c.age == Citizen.Age.ADULT ? 60 * priceLevel * Math.max(0.2, 1 + mod(Mod.POVERTY) * -4) : 0;
            }
        }
    }

    private Building pick(List<Building> list, double total, boolean housing) {
        double x = rng.nextDouble() * total;
        for (Building b : list) {
            x -= (housing ? b.type.cap(Cap.HOUSING) : b.type.cap(Cap.JOBS)) * tierMult(b);
            if (x <= 0) return b;
        }
        return list.get(list.size() - 1);
    }

    private void updateCitizens() {
        int slice = month % 4; // a quarter of the sample per month
        for (Citizen c : sample) {
            if (c.id % 4 != slice) continue;
            c.hunger = clamp(foodShortage * 100 + rng.nextGaussian() * 3, 0, 100);
            c.health = clamp(health + rng.nextGaussian() * 8, 0, 100);
            double s = satisfaction + rng.nextGaussian() * 8 - (c.residence < 0 ? 15 : 0) - (c.employed || c.age != Citizen.Age.ADULT ? 0 : 10);
            c.satisfaction = clamp(s, 0, 100);
            c.social = clamp(50 + 0.3 * (satisfaction - 50) + rng.nextGaussian() * 10, 0, 100);
        }
    }

    // ---- events ----

    private void spawn(GameEvent.Type t, int months) {
        for (GameEvent e : events) if (e.type == t) return;
        events.add(new GameEvent(t, months));
        log("EVENT: " + t.title + " - " + t.description);
    }

    private void rollEvents() {
        if (foodShortage > 0.03) spawn(GameEvent.Type.FOOD_SHORTAGE, 4);
        if (homelessRate() > 0.08) spawn(GameEvent.Type.HOUSING_CRISIS, 6);
        if (condition < 45) spawn(GameEvent.Type.INFRASTRUCTURE_FAILURE, 4);
        if (pollution > 60) spawn(GameEvent.Type.POLLUTION_CRISIS, 6);
        if (health < 45) spawn(GameEvent.Type.HEALTH_EMERGENCY, 4);
        if (cap(Cap.JOBS) > pop * 0.62 * 0.85 * 1.15 && month % 6 == 0) spawn(GameEvent.Type.LABOR_SHORTAGE, 6);
        double recession = 0.006 + (inflation > 0.02 ? 0.01 : 0) + (debt > gdp * 3 ? 0.02 : 0);
        if (rng.nextDouble() < recession) spawn(GameEvent.Type.RECESSION, 8);
        if (rng.nextDouble() < 0.008) {
            spawn(GameEvent.Type.DISASTER, 3);
            double resil = cap(Cap.RESILIENCE) + mod(Mod.RESILIENCE);
            double dmg = Math.max(4, 32 - resil * 40 - 10 * Math.min(1, cap(Cap.SAFETY) / Math.max(pop, 1)));
            condition = clamp(condition - dmg, 10, 100);
            health = Math.max(0, health - 3);
            log("Disaster damage to infrastructure: -" + Math.round(dmg) + " (resilience " + String.format("%.2f", resil) + ")");
        }
        if (corruption > 0.15 && rng.nextDouble() < 0.04) spawn(GameEvent.Type.CORRUPTION_SCANDAL, 4);
        if (diplomaticRep() > 45 && rng.nextDouble() < 0.015) spawn(GameEvent.Type.TRADE_OPPORTUNITY, 3);
        if (stage >= 2 && rng.nextDouble() < 0.01) spawn(GameEvent.Type.BREAKTHROUGH, 3);
    }

    private void tickEventsAndTemps() {
        Iterator<GameEvent> it = events.iterator();
        while (it.hasNext()) {
            GameEvent e = it.next();
            if (!e.resolved) {
                switch (e.type) {
                    case INFRASTRUCTURE_FAILURE -> condition = Math.max(10, condition - 1);
                    case CORRUPTION_SCANDAL -> { corruptionShock += 0.005; trust = Math.max(0, trust - 1); }
                    default -> {}
                }
            }
            if (--e.monthsLeft <= 0) it.remove();
        }
        Iterator<double[]> ti = temps.iterator();
        while (ti.hasNext()) if (--ti.next()[2] <= 0) ti.remove();
    }

    private void runPlan() {
        if (plan == null || plan.finished || month < plan.endMonth()) return;
        plan.finished = true;
        plan.lastScore = plan.score(this);
        if (plan.lastScore >= 0.85) {
            reserves += 40000 * priceLevel;
            techBonus += 0.01;
            satisfaction = Math.min(100, satisfaction + 3);
            log(String.format("Five-year plan SUCCEEDED (%.0f%%): bonus funds and +1%% productivity.", plan.lastScore * 100));
        } else if (plan.lastScore < 0.5) {
            trust = Math.max(0, trust - 8);
            satisfaction = Math.max(0, satisfaction - 5);
            corruptionShock += 0.02;
            log(String.format("Five-year plan FAILED (%.0f%%): public trust and satisfaction fall.", plan.lastScore * 100));
        } else {
            log(String.format("Five-year plan partly met (%.0f%%).", plan.lastScore * 100));
        }
    }

    private void updatePerformance() {
        double p = Math.max(pop, 1);
        performance.put(Dept.PUBLIC_WORKS, 100 * (0.4 * Math.min(1, cap(Cap.HOUSING) / p) + 0.3 * commuteQuality() + 0.3 * condition / 100));
        performance.put(Dept.TREASURY, clamp(financialStability(), 0, 100));
        performance.put(Dept.CIVIL_AFFAIRS, (100 * employmentRate + health + education + 100 * (1 - poverty)) / 4);
        performance.put(Dept.AGRICULTURE, clamp(100 * (1 - foodShortage * 4), 0, 100));
        performance.put(Dept.FOREIGN_AFFAIRS, diplomaticRep());
        performance.put(Dept.SECURITY, clamp(0.7 * safety + 30 * Math.min(1, (cap(Cap.RESILIENCE) + mod(Mod.RESILIENCE)) / 0.3), 0, 100));
        performance.put(Dept.COMMERCE, clamp(70 * Math.min(1, industrialOut / Math.max(1, cap(Cap.OUTPUT))) + 30 - inflation * 500, 0, 100));
        performance.put(Dept.RESOURCES_ENVIRONMENT, environmentalQuality());
        performance.put(Dept.JUSTICE, trust);
    }

    private void returnExcessBudget() {
        double refunded = 0;
        for (Dept d : Dept.values()) {
            double cap = monthlyBudget * share.get(d) * 2;
            double b = budget.get(d);
            if (b > cap) {
                reserves += b - cap;
                refunded += b - cap;
                budget.put(d, cap);
            }
        }
        spending = monthlyBudget - refunded;
    }

    // ===================================================================================
    //  Reports
    // ===================================================================================

    public String dashboard() {
        StringBuilder s = new StringBuilder();
        s.append(String.format("Month %d (year %d) | Stage %d: %s%n", month, month / 12 + 1, stage, Stages.NAMES[stage - 1]));
        s.append(String.format("Population %,.0f | Housing %,.0f (homeless %.1f%%) | Employment %.1f%% | Satisfaction %.0f%n",
                pop, housingCapacity(), homelessRate() * 100, employmentRate * 100, satisfaction));
        s.append(String.format("GDP %,.0f/mo (growth %+.1f%%) | Revenue %,.0f | Spending %,.0f | Reserves %,.0f | Debt %,.0f%n",
                gdp, growth * 100, revenue, spending, reserves, debt));
        s.append(String.format("Food stock %,.0f (shortage %.1f%%) | Energy reserve %,.0f (supply %.0f%%) | Pollution %.0f | Health %.0f%n",
                foodStock, foodShortage * 100, energyReserve, energyRatio * 100, pollution, health));
        s.append(String.format("Safety %.0f | Trust in justice %.0f | Corruption %.1f%% | Inequality %.2f | Poverty %.1f%% | Infrastructure %.0f%n",
                safety, trust, corruption * 100, inequality, poverty * 100, condition));
        return s.toString();
    }

    public String deptReport(Dept d) {
        StringBuilder s = new StringBuilder();
        s.append(String.format("%s (%s) - performance %.0f | budget share %.0f%% | balance %,.0f%n",
                d.en, d.th, performance.get(d), share.get(d) * 100, budget.get(d)));
        for (PolicyDef p : reg.forDept(d)) {
            int l = policyLevel(p.id());
            String st = l == 0 ? "off" : (suspended.contains(p.id()) ? "SUSPENDED" : "level " + l);
            s.append(String.format("  %-36s %-12s cost/lvl %,6.0f%s%n", p.name(), st, p.costPerLevel() * priceLevel,
                    stage < p.minStage() ? "  [unlocks stage " + p.minStage() + "]" : ""));
        }
        return s.toString();
    }

    public String stageReport() {
        StringBuilder s = new StringBuilder("Stage " + stage + ": " + Stages.NAMES[stage - 1] + "\n");
        for (Stages.Req r : Stages.requirementsFrom(stage)) {
            s.append(String.format("  [%s] %-32s %,10.1f (need %s %,.1f)%n", r.met(this) ? "x" : " ", r.text(),
                    r.value().applyAsDouble(this), r.atLeast() ? ">=" : "<=", r.target()));
        }
        return s.toString();
    }

    // ===================================================================================
    //  Persistence (plain text so the Minecraft layer can store it in the world folder)
    // ===================================================================================

    public String save() {
        StringBuilder s = new StringBuilder("metro-save-v1\n");
        kv(s, "month", month); kv(s, "stage", stage); kv(s, "reserves", reserves); kv(s, "priceLevel", priceLevel);
        kv(s, "taxRate", taxRate); kv(s, "monthlyBudget", monthlyBudget); kv(s, "pop", pop);
        kv(s, "employmentRate", employmentRate); kv(s, "satisfaction", satisfaction); kv(s, "health", health);
        kv(s, "education", education); kv(s, "safety", safety); kv(s, "trust", trust); kv(s, "pollution", pollution);
        kv(s, "corruption", corruption); kv(s, "inequality", inequality); kv(s, "poverty", poverty);
        kv(s, "foodStock", foodStock); kv(s, "energyReserve", energyReserve); kv(s, "condition", condition);
        kv(s, "monthsNoShortage", monthsNoShortage); kv(s, "unrestMonths", unrestMonths);
        kv(s, "techBonus", techBonus); kv(s, "corruptionShock", corruptionShock); kv(s, "upgradeFund", upgradeFund);
        kv(s, "gdp", gdp); kv(s, "nextId", nextBuildingId);
        for (Dept d : Dept.values()) {
            kv(s, "share." + d.name(), share.get(d));
            kv(s, "budget." + d.name(), budget.get(d));
        }
        for (Map.Entry<String, Integer> e : level.entrySet()) kv(s, "policy." + e.getKey(), e.getValue());
        for (Map.Entry<BuildingType, Double> e : buildProgress.entrySet()) kv(s, "progress." + e.getKey().name(), e.getValue());
        for (Building b : buildings) {
            s.append("b=").append(b.id).append(',').append(b.type.name()).append(',').append(b.tier).append(',')
                    .append(b.placed).append(',').append(b.dept == null ? "-" : b.dept.name()).append(',').append(b.pos).append('\n');
        }
        for (double[] t : temps) s.append("temp=").append((int) t[0]).append(',').append(t[1]).append(',').append((int) t[2]).append('\n');
        for (GameEvent e : events) s.append("event=").append(e.type.name()).append(',').append(e.monthsLeft).append(',').append(e.resolved).append('\n');
        if (plan != null) {
            s.append("plan=").append(plan.startMonth).append(',').append(plan.popTarget).append(',').append(plan.gdpTarget).append(',')
                    .append(plan.employmentTarget).append(',').append(plan.satisfactionTarget).append(',').append(plan.stageTarget)
                    .append(',').append(plan.finished).append(',').append(plan.lastScore).append('\n');
        }
        return s.toString();
    }

    private static void kv(StringBuilder s, String k, Object v) {
        s.append(k).append('=').append(v).append('\n');
    }

    public static CitySim load(String text, SimConfig cfg, PolicyRegistry reg) {
        CitySim c = new CitySim(cfg, reg, true);
        String[] lines = text.split("\n");
        if (lines.length == 0 || !lines[0].equals("metro-save-v1")) throw new IllegalArgumentException("not a metro save");
        for (int i = 1; i < lines.length; i++) {
            String ln = lines[i];
            int eq = ln.indexOf('=');
            if (eq < 0) continue;
            String k = ln.substring(0, eq), v = ln.substring(eq + 1);
            switch (k) {
                case "month" -> c.month = Integer.parseInt(v);
                case "stage" -> c.stage = Integer.parseInt(v);
                case "reserves" -> c.reserves = Double.parseDouble(v);
                case "priceLevel" -> c.priceLevel = Double.parseDouble(v);
                case "taxRate" -> c.taxRate = Double.parseDouble(v);
                case "monthlyBudget" -> c.monthlyBudget = Double.parseDouble(v);
                case "pop" -> c.pop = Double.parseDouble(v);
                case "employmentRate" -> c.employmentRate = Double.parseDouble(v);
                case "satisfaction" -> c.satisfaction = Double.parseDouble(v);
                case "health" -> c.health = Double.parseDouble(v);
                case "education" -> c.education = Double.parseDouble(v);
                case "safety" -> c.safety = Double.parseDouble(v);
                case "trust" -> c.trust = Double.parseDouble(v);
                case "pollution" -> c.pollution = Double.parseDouble(v);
                case "corruption" -> c.corruption = Double.parseDouble(v);
                case "inequality" -> c.inequality = Double.parseDouble(v);
                case "poverty" -> c.poverty = Double.parseDouble(v);
                case "foodStock" -> c.foodStock = Double.parseDouble(v);
                case "energyReserve" -> c.energyReserve = Double.parseDouble(v);
                case "condition" -> c.condition = Double.parseDouble(v);
                case "monthsNoShortage" -> c.monthsNoShortage = Integer.parseInt(v);
                case "unrestMonths" -> c.unrestMonths = Integer.parseInt(v);
                case "techBonus" -> c.techBonus = Double.parseDouble(v);
                case "corruptionShock" -> c.corruptionShock = Double.parseDouble(v);
                case "upgradeFund" -> c.upgradeFund = Double.parseDouble(v);
                case "gdp" -> c.gdp = Double.parseDouble(v);
                case "nextId" -> c.nextBuildingId = Integer.parseInt(v);
                case "b" -> {
                    String[] f = v.split(",");
                    Building b = new Building(Integer.parseInt(f[0]), BuildingType.valueOf(f[1]), Integer.parseInt(f[2]),
                            Boolean.parseBoolean(f[3]), f[4].equals("-") ? null : Dept.valueOf(f[4]));
                    b.pos = Long.parseLong(f[5]);
                    c.buildings.add(b);
                }
                case "temp" -> {
                    String[] f = v.split(",");
                    c.temps.add(new double[]{Integer.parseInt(f[0]), Double.parseDouble(f[1]), Integer.parseInt(f[2])});
                }
                case "event" -> {
                    String[] f = v.split(",");
                    GameEvent e = new GameEvent(GameEvent.Type.valueOf(f[0]), Integer.parseInt(f[1]));
                    e.resolved = Boolean.parseBoolean(f[2]);
                    c.events.add(e);
                }
                case "plan" -> {
                    String[] f = v.split(",");
                    c.plan = new FiveYearPlan(Integer.parseInt(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2]),
                            Double.parseDouble(f[3]), Double.parseDouble(f[4]), Integer.parseInt(f[5]));
                    c.plan.finished = Boolean.parseBoolean(f[6]);
                    c.plan.lastScore = Double.parseDouble(f[7]);
                }
                default -> {
                    if (k.startsWith("share.")) c.share.put(Dept.valueOf(k.substring(6)), Double.parseDouble(v));
                    else if (k.startsWith("budget.")) c.budget.put(Dept.valueOf(k.substring(7)), Double.parseDouble(v));
                    else if (k.startsWith("policy.")) c.level.put(k.substring(7), Integer.parseInt(v));
                    else if (k.startsWith("progress.")) c.buildProgress.put(BuildingType.valueOf(k.substring(9)), Double.parseDouble(v));
                }
            }
        }
        c.computeCaps();
        for (int i = 0; i < cfg.sampleSize; i++) c.sample.add(new Citizen(i, c.rng));
        c.rebalanceSample();
        c.updatePerformance();
        return c;
    }
}
