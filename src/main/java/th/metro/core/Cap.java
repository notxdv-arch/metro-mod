package th.metro.core;

/** A capacity a building provides to the city. Service capacities are "people served". */
public enum Cap {
    HOUSING,     // beds
    JOBS,        // workplaces
    FOOD,        // food units per month
    STORAGE,     // food storage units
    ENERGY_OUT,  // energy generated
    ENERGY_USE,  // energy consumed
    WATER,       // people served with clean water
    POLLUTION,   // pollution points emitted
    HEALTH,      // people served by healthcare
    EDU,         // people served by education
    SAFETY,      // people served by police/fire
    JUSTICE,     // people served by courts/legal aid
    GREEN,       // green-space points (absorb pollution)
    RECYCLING,   // waste/pollution points removed
    TRANSIT,     // commuters served
    OUTPUT,      // industrial output units
    DISTRIB,     // people served by markets/distribution
    RESILIENCE,  // disaster-response capability points
    ADMIN        // administrative capacity (suppresses corruption)
}
