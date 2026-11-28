import th.metro.core.*;

import java.nio.file.Path;

/** Headless checks of the simulation core. Run with selftest/run.sh. Exits non-zero on failure. */
public class SelfTest {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "  PASS  " : "  FAIL  ") + what);
        if (!ok) failures++;
    }

    static PolicyRegistry reg;

    static CitySim fresh() {
        SimConfig c = new SimConfig();
        return new CitySim(c, reg);
    }

    static void run(CitySim s, int months) {
        for (int i = 0; i < months; i++) s.stepMonth();
    }

    /** A sensible player strategy: choose policies, then size the budget and department shares to pay for them. */
    static void balanced(CitySim s) {
        Object[][] plan = {
                {"pw.public_housing", 2}, {"pw.utilities", 1}, {"pw.industrial_city", 1}, {"ag.cooperatives", 1},
                {"ag.food_security", 1}, {"cv.healthcare", 1}, {"cv.public_education", 1}, {"cm.local_industry", 1},
                {"tr.audit", 1}, {"ju.anti_corruption", 1}, {"rs.waste_management", 1}, {"fa.diplomatic_cooperation", 1},
                {"fa.south_south", 1}, {"sc.personnel", 1}};
        java.util.EnumMap<Dept, Double> cost = new java.util.EnumMap<>(Dept.class);
        for (Dept d : Dept.values()) cost.put(d, d == Dept.PUBLIC_WORKS ? 1500.0 : 300.0); // maintenance / slack
        for (Object[] p : plan) {
            s.setPolicy((String) p[0], (Integer) p[1]);
            PolicyDef def = reg.get((String) p[0]);
            cost.merge(def.dept(), def.costPerLevel() * (Integer) p[1] * 1.15, Double::sum);
        }
        double total = 0;
        for (double c : cost.values()) total += c;
        s.setMonthlyBudget(total);
        for (Dept d : Dept.values()) s.share.put(d, cost.get(d) / total);
        s.setTaxRate(0.28);
    }

    public static void main(String[] a) throws Exception {
        reg = PolicyRegistry.load(Path.of("src/main/resources/data/metro/policies.tsv"));
        System.out.println("Loaded " + reg.all().size() + " policies; per department:");
        for (Dept d : Dept.values()) System.out.println("  " + d.en + ": " + reg.forDept(d).size());

        System.out.println("\n[1] Policy -> real effect (public housing)");
        CitySim off = fresh(), on = fresh();
        on.setPolicy("pw.public_housing", 2);
        double housing0 = on.housingCapacity();
        run(off, 36);
        run(on, 36);
        check(on.count(BuildingType.PUBLIC_HOUSING) > off.count(BuildingType.PUBLIC_HOUSING),
                "housing policy built more housing blocks (" + on.count(BuildingType.PUBLIC_HOUSING) + " vs " + off.count(BuildingType.PUBLIC_HOUSING) + ")");
        check(on.housingCapacity() > housing0, "housing capacity rose from " + (int) housing0 + " to " + (int) on.housingCapacity());
        CitySim m1 = fresh(), m0 = fresh();
        m1.setPolicy("pw.public_housing", 1);
        m1.stepMonth();
        m0.stepMonth();
        double spent = m0.budget.get(Dept.PUBLIC_WORKS) - m1.budget.get(Dept.PUBLIC_WORKS);
        check(Math.abs(spent - 2200) < 1.0, "level-1 housing policy took exactly 2200 from the Public Works budget in one month (took " + Math.round(spent) + ")");

        System.out.println("\n[2] Empty department budget suspends the policy");
        CitySim starved = fresh();
        starved.setPolicy("pw.public_housing", 3);
        starved.setShare(Dept.PUBLIC_WORKS, 0.0);
        run(starved, 12);
        check(starved.suspended.contains("pw.public_housing"), "policy suspended with 0% Public Works budget");
        check(starved.count(BuildingType.PUBLIC_HOUSING) == 10, "no housing built while suspended");

        System.out.println("\n[3] Neglect has consequences (no environment budget, heavy industry)");
        CitySim green = fresh(), dirty = fresh();
        for (CitySim s : new CitySim[]{green, dirty}) {
            s.setPolicy("pw.industrial_city", 3);
        }
        green.setPolicy("rs.pollution_reduction", 2);
        green.setPolicy("rs.waste_management", 2);
        dirty.setShare(Dept.RESOURCES_ENVIRONMENT, 0.0);
        run(green, 48);
        run(dirty, 48);
        check(dirty.pollution > green.pollution, String.format("pollution higher without environment budget (%.0f vs %.0f)", dirty.pollution, green.pollution));
        check(dirty.health < green.health, String.format("health lower in polluted city (%.0f vs %.0f)", dirty.health, green.health));

        System.out.println("\n[4] Food: citizens must eat, shortages hurt");
        CitySim hungry = fresh();
        hungry.setShare(Dept.AGRICULTURE, 0.0);
        hungry.setPolicy("pw.public_housing", 3);
        run(hungry, 60);
        System.out.println("      pop " + (int) hungry.pop + ", food shortage " + String.format("%.1f%%", hungry.foodShortage * 100)
                + ", satisfaction " + (int) hungry.satisfaction);
        check(hungry.foodShortage > 0, "population outgrew food supply without agriculture funding");

        System.out.println("\n[5] Stage advance rebuilds the physical city");
        CitySim st = fresh();
        st.cfg.autoPlace = false; // simulate the world layer: nothing counts until placed
        CitySim stage = new CitySim(st.cfg, reg);
        stage.setPolicy("pw.public_housing", 1);
        run(stage, 6);
        check(stage.pendingPlacement().isEmpty() || stage.pendingPlacement().stream().allMatch(b -> !b.placed),
                "new buildings wait for physical placement");
        double h1 = stage.housingCapacity();
        for (Building b : stage.pendingPlacement()) stage.confirmPlaced(b.id, 1L);
        stage.stepMonth();
        check(stage.housingCapacity() >= h1, "confirmed buildings provide capacity");
        stage.stage = 2; // force for the test
        stage.setPolicy("tr.welfare_fund", 0);
        run(stage, 12);
        long rebuilding = stage.buildings.stream().filter(b -> b.tier == 2).count();
        check(rebuilding > 0, rebuilding + " buildings queued for retrofit to tier 2 (" + stage.pendingPlacement().size() + " awaiting rebuild)");
        String key = stage.buildings.stream().filter(b -> b.tier == 2).map(Building::templateKey).findFirst().orElse("-");
        check(key.endsWith("/t2"), "template key for world layer: " + key);
        double before = stage.housingCapacity();
        for (Building b : stage.pendingPlacement()) stage.confirmPlaced(b.id, 2L);
        stage.stepMonth();
        check(stage.housingCapacity() >= before, "rebuilt tier-2 buildings restore capacity");

        System.out.println("\n[6] Save / load round trip");
        CitySim orig = fresh();
        balanced(orig);
        run(orig, 30);
        String txt = orig.save();
        CitySim back = CitySim.load(txt, new SimConfig(), reg);
        check(Math.abs(back.pop - orig.pop) < 1e-9 && back.month == orig.month && back.buildings.size() == orig.buildings.size()
                && back.level.equals(orig.level), "state identical after reload (pop " + (int) back.pop + ", " + back.buildings.size() + " buildings)");
        run(back, 12);
        check(back.pop > 0, "reloaded city keeps simulating");

        System.out.println("\n[7] Citizen sampling cost");
        CitySim big = fresh();
        balanced(big);
        long t0 = System.nanoTime();
        run(big, 120);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        check(ms < 2000, "120 months with " + big.sample.size() + " sampled citizens in " + ms + " ms");
        Citizen c = big.sample.get(7);
        System.out.println("      sample citizen: " + c.name + ", " + c.age + ", " + c.occupation + ", income " + (int) c.income
                + ", residence #" + c.residence + ", workplace #" + c.workplace);
        StringBuilder day = new StringBuilder("      day: ");
        for (int h = 0; h < 24000; h += 3000) day.append(c.activityAt(h)).append(' ');
        System.out.println(day);

        System.out.println("\n[8] Balanced strategy over 10 years");
        CitySim g = fresh();
        balanced(g);
        for (int y = 1; y <= 10; y++) {
            run(g, 12);
            System.out.printf("  y%-2d pop %6.0f  housing %6.0f  emp %5.1f%%  sat %4.0f  gdp %8.0f  reserves %9.0f  food %5.1f%%  poll %3.0f  corr %4.1f%%  stage %d%n",
                    y, g.pop, g.housingCapacity(), g.employmentRate * 100, g.satisfaction, g.gdp, g.reserves, g.foodShortage * 100,
                    g.pollution, g.corruption * 100, g.stage);
        }
        System.out.println(g.stageReport());

        System.out.println("[9] Do-nothing baseline over 10 years");
        CitySim n = fresh();
        for (int y = 1; y <= 10; y++) {
            run(n, 12);
            if (y % 3 == 1) System.out.printf("  y%-2d pop %6.0f  housing %6.0f  emp %5.1f%%  sat %4.0f  gdp %8.0f  reserves %9.0f  food %5.1f%%  poll %3.0f%n",
                    y, n.pop, n.housingCapacity(), n.employmentRate * 100, n.satisfaction, n.gdp, n.reserves, n.foodShortage * 100, n.pollution);
        }

        System.out.println("\n" + (failures == 0 ? "ALL CHECKS PASSED" : failures + " CHECK(S) FAILED"));
        System.exit(failures == 0 ? 0 : 1);
    }
}
