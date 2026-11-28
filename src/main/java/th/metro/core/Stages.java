package th.metro.core;

import java.util.List;
import java.util.function.ToDoubleFunction;

/** The five development stages: names, how the city physically looks, and advancement requirements. */
public final class Stages {
    private Stages() {}

    public static final String[] NAMES = {
            "Socialist Foundation", "Economic Modernization", "Institutional Development",
            "Scientific Development", "Modern Socialist Metropolis"};

    /** Architecture the world layer builds at each tier. Buildings are rebuilt to this when the stage advances. */
    public static final String[] LOOK = {
            "Low-rise brick and concrete, bare roads, cooperative farmland, smokestacks, few trees",
            "Industrial expansion: factory belts, cranes, wider arterial roads, first apartment slabs",
            "Modern civic architecture: glass-and-concrete administration blocks, plazas, signage",
            "Sustainable infrastructure: green roofs, solar arrays, wind farms, tree-lined transit corridors",
            "Advanced metropolis: towers, maglev/transit loops, data hubs, integrated parks and renewables"};

    public record Req(String text, ToDoubleFunction<CitySim> value, double target, boolean atLeast) {
        public boolean met(CitySim s) {
            double v = value.applyAsDouble(s);
            return atLeast ? v >= target : v <= target;
        }
    }

    /** Requirements to advance FROM the given stage to the next. Empty for the final stage. */
    public static List<Req> requirementsFrom(int stage) {
        return switch (stage) {
            case 1 -> List.of(
                    new Req("Population", s -> s.pop, 2000, true),
                    new Req("Citizen satisfaction", s -> s.satisfaction, 58, true),
                    new Req("Employment rate", s -> s.employmentRate * 100, 90, true),
                    new Req("Homelessness %", s -> s.homelessRate() * 100, 5, false),
                    new Req("Months without food shortage", s -> s.monthsNoShortage, 6, true),
                    new Req("Cooperative farms", s -> s.count(BuildingType.COOP_FARM), 12, true),
                    new Req("Poverty %", s -> s.poverty * 100, 26, false));
            case 2 -> List.of(
                    new Req("Population", s -> s.pop, 4000, true),
                    new Req("Factories", s -> s.count(BuildingType.FACTORY), 6, true),
                    new Req("Employment rate", s -> s.employmentRate * 100, 92, true),
                    new Req("Education index", s -> s.education, 55, true),
                    new Req("Corruption %", s -> s.corruption * 100, 10, false),
                    new Req("Trade partnership strength", s -> s.diplomaticRep(), 45, true),
                    new Req("Citizen satisfaction", s -> s.satisfaction, 60, true));
            case 3 -> List.of(
                    new Req("Population", s -> s.pop, 7000, true),
                    new Req("Universities", s -> s.count(BuildingType.UNIVERSITY), 1, true),
                    new Req("Data centers", s -> s.count(BuildingType.DATA_CENTER), 1, true),
                    new Req("Education index", s -> s.education, 68, true),
                    new Req("Trust in justice", s -> s.trust, 62, true),
                    new Req("Corruption %", s -> s.corruption * 100, 8, false),
                    new Req("Infrastructure condition", s -> s.condition, 75, true));
            case 4 -> List.of(
                    new Req("Population", s -> s.pop, 10000, true),
                    new Req("Pollution index", s -> s.pollution, 25, false),
                    new Req("Renewable energy share %", s -> s.renewableShare() * 100, 35, true),
                    new Req("Public health index", s -> s.health, 75, true),
                    new Req("Inequality (Gini x100)", s -> s.inequality * 100, 36, false),
                    new Req("Citizen satisfaction", s -> s.satisfaction, 68, true));
            default -> List.of();
        };
    }
}
