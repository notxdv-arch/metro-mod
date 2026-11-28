package th.metro.core;

/**
 * A sampled citizen. The city keeps a fixed-size sample of individuals that each represent
 * pop/sampleSize real people. Nearby sample citizens can be shown as entities by the world
 * layer (detailed AI via {@link #activityAt}); everyone else exists only in the aggregate model.
 */
public final class Citizen {
    public enum Age { CHILD, ADULT, ELDER }
    public enum Activity { SLEEP, COMMUTE, WORK, SCHOOL, EAT, LEISURE, HEALTHCARE }

    public final int id;
    public final String name;
    public final int household;
    public Age age;
    public String occupation = "Unemployed";
    public double income;
    public int residence = -1;   // building id, -1 = homeless
    public int workplace = -1;   // building id, -1 = none
    public int educationLevel;   // 0..3
    public boolean employed;
    public double health = 70, hunger = 0, satisfaction = 60, social = 50;

    private static final String[] FAMILY = {"Wang", "Li", "Zhang", "Chen", "Liu", "Yang", "Huang", "Zhao", "Wu", "Zhou", "Xu", "Sun", "Ma", "Zhu", "Hu", "Guo"};
    private static final String[] GIVEN = {"Wei", "Mei", "Jun", "Lan", "Hao", "Xiu", "Ming", "Yan", "Tao", "Fang", "Lei", "Ping", "Qiang", "Hua", "Jing", "Bo"};

    public Citizen(int id, java.util.Random rng) {
        this.id = id;
        this.name = FAMILY[rng.nextInt(FAMILY.length)] + " " + GIVEN[rng.nextInt(GIVEN.length)];
        this.household = id / 3;
        double r = rng.nextDouble();
        this.age = r < 0.20 ? Age.CHILD : (r < 0.82 ? Age.ADULT : Age.ELDER);
        this.educationLevel = age == Age.CHILD ? 0 : rng.nextInt(3);
    }

    public static String occupationFor(BuildingType t) {
        return switch (t) {
            case COOP_FARM, GREENHOUSE, GRAIN_STORE -> "Farmer";
            case FACTORY -> "Factory worker";
            case HOSPITAL -> "Medical staff";
            case SCHOOL, UNIVERSITY -> "Teacher";
            case POLICE_STATION, FIRE_STATION, DISASTER_CENTER -> "Security officer";
            case COURTHOUSE, REHAB_CENTER -> "Judicial staff";
            case HQ -> "Civil servant";
            case MARKET -> "Merchant";
            case TRANSIT_STATION -> "Transit worker";
            case COAL_PLANT, SOLAR_PLANT, WIND_FARM, WATER_PLANT -> "Utility technician";
            case RECYCLING_CENTER, PARK -> "Environmental worker";
            case DATA_CENTER -> "Engineer";
            default -> "Construction worker";
        };
    }

    /** Daily routine. {@code dayTime} is Minecraft's 0..23999 (0 = 06:00). */
    public Activity activityAt(long dayTime) {
        double h = (((dayTime % 24000) / 1000.0) + 6.0) % 24.0;
        boolean sleeping = h >= 22 || h < 6;
        if (sleeping) return Activity.SLEEP;
        if (health < 35 && h >= 9 && h < 11) return Activity.HEALTHCARE;
        if (age == Age.CHILD) {
            if (h >= 8 && h < 15) return h >= 12 && h < 13 ? Activity.EAT : Activity.SCHOOL;
            return h >= 18 && h < 19 ? Activity.EAT : Activity.LEISURE;
        }
        if (age == Age.ELDER || !employed) {
            if (h >= 12 && h < 13 || h >= 18 && h < 19) return Activity.EAT;
            return Activity.LEISURE;
        }
        if (h >= 6 && h < 8 || h >= 17 && h < 18) return Activity.COMMUTE;
        if (h >= 12 && h < 13) return Activity.EAT;
        if (h >= 8 && h < 17) return Activity.WORK;
        if (h >= 18 && h < 19) return Activity.EAT;
        return Activity.LEISURE;
    }
}
