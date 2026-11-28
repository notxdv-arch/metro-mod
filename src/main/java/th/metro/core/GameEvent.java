package th.metro.core;

import java.util.List;
import java.util.function.Consumer;

/** Dynamic events. Each active event has government responses with real costs and effects. */
public final class GameEvent {
    public enum Type {
        RECESSION("Economic recession", "Demand has collapsed; productivity is falling."),
        FOOD_SHORTAGE("Food shortage", "Stocks cannot cover consumption."),
        HOUSING_CRISIS("Housing crisis", "Many citizens have no home."),
        INFRASTRUCTURE_FAILURE("Infrastructure failures", "Neglected infrastructure is breaking down."),
        DISASTER("Natural disaster", "A disaster has struck the metropolis."),
        TRADE_OPPORTUNITY("International trade opportunity", "A partner offers a trade deal."),
        POLLUTION_CRISIS("Environmental pollution", "Pollution has reached dangerous levels."),
        LABOR_SHORTAGE("Labor shortage", "There are more jobs than workers."),
        BREAKTHROUGH("Technological breakthrough", "Researchers have a promising advance."),
        CORRUPTION_SCANDAL("Corruption scandal", "Officials are accused of embezzlement."),
        HEALTH_EMERGENCY("Public health emergency", "An outbreak is spreading.");

        public final String title;
        public final String description;

        Type(String title, String description) {
            this.title = title;
            this.description = description;
        }
    }

    public record Option(String label, double cost, Consumer<CitySim> effect) {}

    public final Type type;
    public int monthsLeft;
    public boolean resolved;
    public int chosen = -1;

    public GameEvent(Type type, int monthsLeft) {
        this.type = type;
        this.monthsLeft = monthsLeft;
    }

    /** Response options (costs are scaled by the price level when applied). */
    public static List<Option> options(Type t) {
        return switch (t) {
            case RECESSION -> List.of(
                    new Option("Stimulus spending", 20000, s -> s.addTemp(Mod.PRODUCTIVITY, 0.07)),
                    new Option("Austerity (cut the budget 10% for the period)", 0, s -> s.monthlyBudget *= 0.9));
            case FOOD_SHORTAGE -> List.of(
                    new Option("Emergency food imports", 15000, s -> s.foodStock += s.pop * 0.6),
                    new Option("Rationing (satisfaction hit, no cost)", 0, s -> { s.foodStock += s.pop * 0.25; s.satisfaction -= 4; }));
            case HOUSING_CRISIS -> List.of(
                    new Option("Emergency shelters", 12000, s -> s.addTemp(Mod.SATISFACTION, 0.03)),
                    new Option("Ignore", 0, s -> s.satisfaction -= 3));
            case INFRASTRUCTURE_FAILURE -> List.of(
                    new Option("Emergency repairs", 14000, s -> s.condition = Math.min(100, s.condition + 18)),
                    new Option("Defer repairs", 0, s -> s.condition -= 6));
            case DISASTER -> List.of(
                    new Option("Emergency reconstruction", 15000, s -> s.condition = Math.min(100, s.condition + 15)),
                    new Option("Rely on normal budgets", 0, s -> s.health -= 3));
            case TRADE_OPPORTUNITY -> List.of(
                    new Option("Sign the agreement", 6000, s -> s.addTemp(Mod.TRADE, 0.08)),
                    new Option("Decline", 0, s -> {}));
            case POLLUTION_CRISIS -> List.of(
                    new Option("Emergency clean-up", 12000, s -> s.pollution = Math.max(0, s.pollution - 12)),
                    new Option("Ignore", 0, s -> s.health -= 4));
            case LABOR_SHORTAGE -> List.of(
                    new Option("Training drive", 8000, s -> s.education = Math.min(100, s.education + 5)),
                    new Option("Attract migrants", 0, s -> s.addTemp(Mod.ATTRACT, 0.5)));
            case BREAKTHROUGH -> List.of(
                    new Option("Fund the research", 10000, s -> s.techBonus += 0.04),
                    new Option("Minimal support", 0, s -> s.techBonus += 0.015));
            case CORRUPTION_SCANDAL -> List.of(
                    new Option("Open investigation and prosecute", 8000, s -> { s.corruptionShock -= 0.04; s.trust = Math.min(100, s.trust + 5); }),
                    new Option("Cover it up", 0, s -> { s.corruptionShock += 0.02; s.trust -= 8; }));
            case HEALTH_EMERGENCY -> List.of(
                    new Option("Mass vaccination / treatment", 14000, s -> s.health = Math.min(100, s.health + 10)),
                    new Option("Rely on hospitals alone", 0, s -> s.health -= 6));
        };
    }
}
