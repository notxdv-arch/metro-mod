package th.metro.core;

import java.util.EnumMap;
import java.util.Map;

/**
 * Every building the simulation knows about. Capacities are per building at tier 1;
 * higher tiers (set by the development stage) multiply them. The Minecraft layer maps
 * (type, tier) to a structure template, so a stage change physically rebuilds the city.
 */
public enum BuildingType {
    HQ(null, 0, 1, Cap.ADMIN, 1, Cap.JOBS, 40, Cap.ENERGY_USE, 4),
    PUBLIC_HOUSING(Dept.PUBLIC_WORKS, 6000, 1, Cap.HOUSING, 120, Cap.JOBS, 4, Cap.ENERGY_USE, 3),
    APARTMENT_TOWER(Dept.PUBLIC_WORKS, 14000, 2, Cap.HOUSING, 300, Cap.JOBS, 10, Cap.ENERGY_USE, 8),
    TRANSIT_STATION(Dept.PUBLIC_WORKS, 7000, 1, Cap.TRANSIT, 6000, Cap.JOBS, 20, Cap.ENERGY_USE, 5),
    WATER_PLANT(Dept.PUBLIC_WORKS, 5000, 1, Cap.WATER, 1500, Cap.JOBS, 15, Cap.ENERGY_USE, 4),
    COAL_PLANT(Dept.PUBLIC_WORKS, 9000, 1, Cap.ENERGY_OUT, 120, Cap.POLLUTION, 5, Cap.JOBS, 40),
    DATA_CENTER(Dept.PUBLIC_WORKS, 15000, 3, Cap.ADMIN, 4, Cap.JOBS, 40, Cap.ENERGY_USE, 12),

    COOP_FARM(Dept.AGRICULTURE, 3000, 1, Cap.FOOD, 160, Cap.JOBS, 30),
    GREENHOUSE(Dept.AGRICULTURE, 6000, 2, Cap.FOOD, 260, Cap.JOBS, 20, Cap.ENERGY_USE, 6),
    GRAIN_STORE(Dept.AGRICULTURE, 2500, 1, Cap.STORAGE, 1500, Cap.JOBS, 6),

    FACTORY(Dept.COMMERCE, 8000, 1, Cap.OUTPUT, 100, Cap.JOBS, 80, Cap.ENERGY_USE, 15, Cap.POLLUTION, 3),
    MARKET(Dept.COMMERCE, 3000, 1, Cap.DISTRIB, 4000, Cap.JOBS, 25, Cap.ENERGY_USE, 1),

    SOLAR_PLANT(Dept.RESOURCES_ENVIRONMENT, 7000, 2, Cap.ENERGY_OUT, 60, Cap.JOBS, 6),
    WIND_FARM(Dept.RESOURCES_ENVIRONMENT, 8000, 3, Cap.ENERGY_OUT, 90, Cap.JOBS, 8),
    RECYCLING_CENTER(Dept.RESOURCES_ENVIRONMENT, 5000, 2, Cap.RECYCLING, 5, Cap.JOBS, 30, Cap.ENERGY_USE, 2),
    PARK(Dept.RESOURCES_ENVIRONMENT, 1500, 1, Cap.GREEN, 3, Cap.JOBS, 3),

    HOSPITAL(Dept.CIVIL_AFFAIRS, 9000, 1, Cap.HEALTH, 2500, Cap.JOBS, 60, Cap.ENERGY_USE, 6),
    SCHOOL(Dept.CIVIL_AFFAIRS, 5000, 1, Cap.EDU, 1500, Cap.JOBS, 35, Cap.ENERGY_USE, 2),
    UNIVERSITY(Dept.CIVIL_AFFAIRS, 16000, 3, Cap.EDU, 4000, Cap.JOBS, 120, Cap.ENERGY_USE, 10),

    POLICE_STATION(Dept.SECURITY, 4000, 1, Cap.SAFETY, 2500, Cap.JOBS, 25, Cap.ENERGY_USE, 2),
    FIRE_STATION(Dept.SECURITY, 4000, 1, Cap.SAFETY, 1500, Cap.JOBS, 20, Cap.ENERGY_USE, 2),
    DISASTER_CENTER(Dept.SECURITY, 7000, 1, Cap.RESILIENCE, 0.15, Cap.JOBS, 30, Cap.ENERGY_USE, 4),

    COURTHOUSE(Dept.JUSTICE, 5000, 1, Cap.JUSTICE, 3000, Cap.JOBS, 25, Cap.ENERGY_USE, 2),
    REHAB_CENTER(Dept.JUSTICE, 6000, 2, Cap.JUSTICE, 2000, Cap.JOBS, 20, Cap.ENERGY_USE, 2);

    public final Dept dept;
    public final int cost;
    public final int minStage;
    private final Map<Cap, Double> caps = new EnumMap<>(Cap.class);

    BuildingType(Dept dept, int cost, int minStage, Object... capPairs) {
        this.dept = dept;
        this.cost = cost;
        this.minStage = minStage;
        for (int i = 0; i < capPairs.length; i += 2) {
            caps.put((Cap) capPairs[i], ((Number) capPairs[i + 1]).doubleValue());
        }
    }

    public double cap(Cap c) {
        return caps.getOrDefault(c, 0.0);
    }
}
