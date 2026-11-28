# Architecture

## Layers

```
th.metro.core   pure Java, no Minecraft imports   -> everything that is "game logic"
th.metro.mod    NeoForge glue (thin)              -> tick loop, commands, persistence
(next)          world layer                       -> structures, city generator, citizen entities, GUI
```

The core is advanced by `CitySim.stepMonth()`. The glue calls it every 12,000 ticks.

## Monthly step order (CitySim.stepMonth)

1. Appropriation: monthly budget leaves reserves (negative reserves = debt, with interest) and is split by department share.
2. Maintenance (Public Works pays first). Unpaid maintenance lowers infrastructure condition, which scales capacities.
3. Policies in file order: pay from department budget or be suspended; add modifiers; pour construction money into build progress (skipped for saturated building types).
4. Construction completes (up to 3/type/month); retrofits of buildings older than the current stage's tier.
5. Capacities recomputed from placed buildings (tier multiplier 1 + 0.2 per tier above 1).
6. Economy (jobs, energy, food, GDP, tax, inflation), society (health, education, safety, trust, inequality, poverty, pollution, satisfaction), population.
7. Sample citizens updated (a quarter per month), events rolled and ticked, plan evaluated, department performance, unspent budget over 2x share returned to reserves.

## How the three requested rules are met

- **Simulated citizens:** `CitySim.sample` holds a fixed number of `Citizen` records, each standing for pop/sampleSize people. They get homes and workplaces from real buildings and expose `activityAt(dayTime)` for the world layer. Only sampled citizens near a player should ever become entities.
- **Policies affect gameplay:** `PolicyDef` = cost per level + modifiers + build list. Example: Public Housing at level 2 takes 4,400 from Public Works monthly, pours 85% into PUBLIC_HOUSING progress, each finished block adds 120 beds, homelessness falls, satisfaction and immigration rise. With no budget the policy is suspended and nothing happens.
- **Stages change the city:** `advanceStage()` raises `stage`; every building with `tier < stage` is queued for retrofit (cost = 50% of its build cost, funded from Public Works), goes offline, and reappears at the new tier. The world layer maps `Building.templateKey()` (e.g. `factory/t3`) to a structure. Stage looks are in `Stages.LOOK`.

## World-layer contract (what still has to be written)

- Drain `CitySim.pendingPlacement()`: choose a lot in the right district, place the template for `templateKey()`, then call `confirmPlaced(id, packedPos)`. Set `SimConfig.autoPlace = false` once this exists.
- City generator: districts, roads, nine HQ buildings (`BuildingType.HQ`, `Building.dept`), initial buildings from `seedCity()`.
- Templates: 5 tiers x ~25 building types (structure NBT or procedural builders).
- Citizen entities near players from `sample`; GUI screens over the `/metro` commands; client snapshot sync.

## Tuning

All balance numbers are in `CitySim` (formulas), `BuildingType` (capacities/costs), `policies.tsv` (policy costs/effects/build shares) and `Stages` (requirements). `selftest/SelfTest.java` prints a 10-year trajectory to see the effect of a change.
