package th.metro.mod;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import th.metro.core.CitySim;
import th.metro.core.PolicyRegistry;
import th.metro.core.SimConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * NeoForge entry point. UNVERIFIED against NeoForge 26.x: written from the stable 1.21-era API
 * (event classes and package names may have moved). All game logic lives in th.metro.core.
 *
 * The simulation is server-authoritative: one CitySim per world, advanced from the server tick.
 * Clients never mutate it; they would only receive snapshots (not implemented yet).
 */
@Mod("metro")
public class MetroMod {
    public static final Logger LOG = LoggerFactory.getLogger("metro");

    /** One in-game month = this many server ticks (12000 ticks = 10 real minutes). */
    public static final int TICKS_PER_MONTH = 12000;

    public static CitySim sim;
    public static PolicyRegistry registry;
    private static Path savePath;
    private static int tickCounter;

    public MetroMod(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
        NeoForge.EVENT_BUS.addListener(this::onCommands);
    }

    private void onServerStarted(ServerStartedEvent e) {
        MinecraftServer server = e.getServer();
        try {
            registry = PolicyRegistry.loadBundled();
            savePath = server.getWorldPath(LevelResource.ROOT).resolve("metro_state.txt");
            SimConfig cfg = new SimConfig();
            // v0: the physical placement bridge does not exist yet, so buildings count immediately.
            cfg.autoPlace = true;
            if (Files.exists(savePath)) {
                sim = CitySim.load(Files.readString(savePath, StandardCharsets.UTF_8), cfg, registry);
                LOG.info("Loaded metropolis at month {}", sim.month);
            } else {
                sim = new CitySim(cfg, registry);
                LOG.info("Founded a new metropolis");
            }
        } catch (IOException | RuntimeException ex) {
            LOG.error("Metro failed to start", ex);
            sim = null;
        }
    }

    private void onServerStopping(ServerStoppingEvent e) {
        save();
    }

    private void onServerTick(ServerTickEvent.Post e) {
        if (sim == null) return;
        if (++tickCounter >= TICKS_PER_MONTH) {
            tickCounter = 0;
            sim.stepMonth();
            if (sim.month % 6 == 0) save();
        }
    }

    private void onCommands(RegisterCommandsEvent e) {
        MetroCommands.register(e.getDispatcher());
    }

    public static void save() {
        if (sim == null || savePath == null) return;
        try {
            Files.writeString(savePath, sim.save(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            LOG.error("Could not save metropolis", ex);
        }
    }
}
