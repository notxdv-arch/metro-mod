package th.metro.core;

/** Tunable simulation settings (the Minecraft layer fills these from a config file). */
public final class SimConfig {
    public long seed = 20261128L;
    public int startPop = 1200;
    public double startReserves = 300_000;
    public double taxRate = 0.25;
    public double monthlyBudget = 28_000;
    /** Number of individually-modelled sample citizens; each represents pop/sampleSize people. */
    public int sampleSize = 1500;
    /** If true, new buildings count immediately (headless/testing). If false, the world layer must place them. */
    public boolean autoPlace = true;
    /** Share of Public Works budget spent on retrofitting old-tier buildings after a stage change. */
    public double upgradePriority = 0.5;
}
