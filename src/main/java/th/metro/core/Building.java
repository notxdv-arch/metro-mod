package th.metro.core;

/**
 * A building instance. {@code placed} is false while it exists only on paper (just funded or
 * being rebuilt at a higher tier); it provides no capacity until the world layer physically
 * places the structure and calls {@link CitySim#confirmPlaced(int)}.
 */
public final class Building {
    public final int id;
    public final BuildingType type;
    public int tier;
    public boolean placed;
    public final Dept dept;      // only meaningful for HQ
    public long pos;             // packed block position, set by the world layer (0 = unset)

    public Building(int id, BuildingType type, int tier, boolean placed, Dept dept) {
        this.id = id;
        this.type = type;
        this.tier = tier;
        this.placed = placed;
        this.dept = dept;
    }

    /** Template key the world layer uses to pick a structure, e.g. "public_housing/t3". */
    public String templateKey() {
        return type.name().toLowerCase() + "/t" + tier;
    }
}
