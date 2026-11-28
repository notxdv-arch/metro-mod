package th.metro.core;

import java.util.Map;

/**
 * Data-driven policy definition (loaded from policies.tsv).
 * A policy has three kinds of real effects:
 *  1. it costs money every month (per level) out of its department's budget; if the budget
 *     runs dry the policy is suspended and does nothing that month;
 *  2. it adds modifiers to the economy/society (mods);
 *  3. it funds construction: a share of its cost is poured into build progress for the listed
 *     building types, and finished buildings add physical capacity (housing, farms, hospitals...).
 */
public record PolicyDef(String id, Dept dept, String name, int minStage, double costPerLevel,
                        Map<Mod, Double> mods, Map<BuildingType, Double> build) {
    public static final int MAX_LEVEL = 3;
}
