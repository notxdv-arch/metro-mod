package th.metro.mod;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import th.metro.core.*;

import java.util.List;

/**
 * Text interface to the government (v0). Every command calls straight into CitySim, so each
 * one has a real effect. UNVERIFIED against NeoForge 26.x; the permission check in particular
 * may need updating for Mojang's reworked permission system.
 *
 * Read commands:  /metro status | dept <dept> | stage | events | orders
 * Governing:      /metro policy <id> <0-3> | share <dept> <percent> | budget <amount> | tax <percent>
 *                 /metro advance | respond <event#> <option#> | plan <pop> <gdp> <emp%> <sat> <stage>
 * Testing:        /metro skip <months>
 */
public final class MetroCommands {
    private MetroCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("metro")
                .then(Commands.literal("status").executes(c -> say(c, sim().dashboard())))
                .then(Commands.literal("dept")
                        .then(Commands.argument("dept", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    for (Dept x : Dept.values()) b.suggest(x.name().toLowerCase());
                                    return b.buildFuture();
                                })
                                .executes(c -> {
                                    Dept dept = dept(StringArgumentType.getString(c, "dept"));
                                    return dept == null ? fail(c, "Unknown department") : say(c, sim().deptReport(dept));
                                })))
                .then(Commands.literal("stage").executes(c -> say(c, sim().stageReport() + (sim().canAdvance() ? "Ready: /metro advance" : ""))))
                .then(Commands.literal("events").executes(c -> say(c, events())))
                .then(Commands.literal("orders").executes(c -> say(c, orders())))
                .then(admin(Commands.literal("policy")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    for (PolicyDef p : MetroMod.registry.all()) b.suggest(p.id());
                                    return b.buildFuture();
                                })
                                .then(Commands.argument("level", IntegerArgumentType.integer(0, 3)).executes(c -> {
                                    String id = StringArgumentType.getString(c, "id");
                                    int lvl = IntegerArgumentType.getInteger(c, "level");
                                    return sim().setPolicy(id, lvl) ? say(c, id + " -> level " + lvl) : fail(c, "Cannot set (unknown or locked by stage)");
                                })))))
                .then(admin(Commands.literal("share")
                        .then(Commands.argument("dept", StringArgumentType.word())
                                .then(Commands.argument("percent", DoubleArgumentType.doubleArg(0, 100)).executes(c -> {
                                    Dept dept = dept(StringArgumentType.getString(c, "dept"));
                                    if (dept == null) return fail(c, "Unknown department");
                                    sim().setShare(dept, DoubleArgumentType.getDouble(c, "percent") / 100.0);
                                    return say(c, "Budget share updated (others rescaled to keep 100%).");
                                })))))
                .then(admin(Commands.literal("budget")
                        .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0)).executes(c -> {
                            sim().setMonthlyBudget(DoubleArgumentType.getDouble(c, "amount"));
                            return say(c, "Monthly budget set.");
                        }))))
                .then(admin(Commands.literal("tax")
                        .then(Commands.argument("percent", DoubleArgumentType.doubleArg(5, 50)).executes(c -> {
                            sim().setTaxRate(DoubleArgumentType.getDouble(c, "percent") / 100.0);
                            return say(c, "Base tax rate set.");
                        }))))
                .then(admin(Commands.literal("advance").executes(c ->
                        sim().advanceStage() ? say(c, "Advanced to stage " + sim().stage + ". Existing buildings will be retrofitted.")
                                : fail(c, "Requirements not met. See /metro stage"))))
                .then(admin(Commands.literal("respond")
                        .then(Commands.argument("event", IntegerArgumentType.integer(0))
                                .then(Commands.argument("option", IntegerArgumentType.integer(0, 1)).executes(c ->
                                        sim().respondToEvent(IntegerArgumentType.getInteger(c, "event"), IntegerArgumentType.getInteger(c, "option"))
                                                ? say(c, "Response enacted.") : fail(c, "Cannot respond (resolved, unknown, or not enough reserves)"))))))
                .then(admin(Commands.literal("plan")
                        .then(Commands.argument("pop", DoubleArgumentType.doubleArg(1))
                                .then(Commands.argument("gdp", DoubleArgumentType.doubleArg(1))
                                        .then(Commands.argument("emp", DoubleArgumentType.doubleArg(1, 100))
                                                .then(Commands.argument("sat", DoubleArgumentType.doubleArg(1, 100))
                                                        .then(Commands.argument("stage", IntegerArgumentType.integer(1, 5)).executes(c -> {
                                                            sim().createPlan(DoubleArgumentType.getDouble(c, "pop"), DoubleArgumentType.getDouble(c, "gdp"),
                                                                    DoubleArgumentType.getDouble(c, "emp"), DoubleArgumentType.getDouble(c, "sat"),
                                                                    IntegerArgumentType.getInteger(c, "stage"));
                                                            return say(c, "Five-year plan launched (60 months).");
                                                        }))))))))
                .then(admin(Commands.literal("skip")
                        .then(Commands.argument("months", IntegerArgumentType.integer(1, 120)).executes(c -> {
                            int n = IntegerArgumentType.getInteger(c, "months");
                            for (int i = 0; i < n; i++) sim().stepMonth();
                            MetroMod.save();
                            return say(c, "Advanced " + n + " months.\n" + sim().dashboard());
                        })))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> admin(
            com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> b) {
        // TODO(verify on 26.x): permission API changed in recent Minecraft versions.
        return b.requires(src -> src.hasPermissionLevel(2));
    }

    private static CitySim sim() {
        if (MetroMod.sim == null) throw new IllegalStateException("Metropolis not loaded");
        return MetroMod.sim;
    }

    private static Dept dept(String s) {
        for (Dept d : Dept.values()) if (d.name().equalsIgnoreCase(s)) return d;
        return null;
    }

    private static int say(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendFailure(Component.literal(text));
        return 0;
    }

    private static String events() {
        StringBuilder s = new StringBuilder();
        List<GameEvent> ev = sim().events;
        if (ev.isEmpty()) return "No active events.";
        for (int i = 0; i < ev.size(); i++) {
            GameEvent e = ev.get(i);
            s.append(i).append(": ").append(e.type.title).append(" (").append(e.monthsLeft).append(" months left")
                    .append(e.resolved ? ", resolved" : "").append(")\n");
            if (!e.resolved) {
                List<GameEvent.Option> o = GameEvent.options(e.type);
                for (int j = 0; j < o.size(); j++) s.append("   ").append(j).append(") ").append(o.get(j).label())
                        .append(" [cost ").append(Math.round(o.get(j).cost() * sim().priceLevel)).append("]\n");
            }
        }
        return s.toString();
    }

    private static String orders() {
        List<Building> p = sim().pendingPlacement();
        if (p.isEmpty()) return "No buildings awaiting placement.";
        StringBuilder s = new StringBuilder();
        for (Building b : p) s.append("#").append(b.id).append(" ").append(b.templateKey()).append("\n");
        return s.toString();
    }
}
