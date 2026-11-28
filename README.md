# Communist Metropolitan Administration (Minecraft mod) — v0.1 foundation

A city-government simulation for Minecraft (NeoForge). This is the **foundation**: the simulation core is
implemented and tested; the Minecraft world layer (city generation, structures, citizen entities, GUI) is not.

## Honest status

| Area | Status |
|---|---|
| Simulation core (economy, budgets, policies, citizens, stages, events, five-year plan, save/load) | **Implemented, tested headlessly** (`selftest/run.sh`) |
| 61 policies in 9 departments (data-driven, `policies.tsv`) | **Implemented.** All cost money, apply modifiers, many fund real construction |
| Policies change the physical city | **Core done** (build orders, tiers, retrofit queue). **World placement not done** |
| Five stages change the look of the city | **Core done** (stage → building tier → template key `type/tN`, retrofit costs money and takes buildings offline). **Structures/templates not done** |
| Citizens: LOD simulation | **Done** (1,500-citizen sample, quarter updated per month, daily schedule function). **No entities yet** |
| Events (11 of the 14 requested) | **Done** with costed responses. Missing: industrial expansion, population growth, foreign investment |
| Foreign Affairs | **Modifier-only** (trade bonus, food-import capacity). No neighbouring cities/countries, no negotiation |
| Security / Justice | **Coverage metrics only** (safety, disaster resilience, trust). No crime/prison/court case simulation |
| NeoForge glue (`/metro` commands, tick loop, world-folder save) | **Written, NOT compiled or run.** API names for 26.x are unverified |
| City generation, roads, districts, 9 HQ buildings, skyscrapers | **Not started** |
| GUI, textures, custom blocks/items/NPCs | **Not started** (text commands only) |
| Multiplayer | Server-authoritative by design; no client sync |
| Playable test world, demo of the nine departments | **Not delivered** (the headless demo below covers department mechanics) |

## Run the simulation tests (needs only a JDK 17+)

```
./selftest/run.sh
```

It checks, among other things: a housing policy builds real housing and takes exactly its cost from the
Public Works budget; a department with no budget suspends its policies; neglect raises pollution and lowers
health; citizens outgrow an unfunded food supply; a stage change queues retrofits and buildings are offline
until rebuilt; save/load round-trips; 10 simulated years of 1,500 sampled citizens take well under a second.

## Build the mod (untested)

Target in `gradle.properties`: Minecraft **26.1.2**, NeoForge **26.1.2.126**, Java **25**, Gradle 9.1+,
ModDevGradle 2.0.141. Those numbers come from NeoForge's published notes and third-party release pages;
confirm the current versions at https://neoforged.net before building, and change `gradle.properties` if needed.

```
./gradlew build        # produces build/libs/metro-0.1.0.jar
./gradlew runServer
```

In-game (op level): `/metro status`, `/metro dept public_works`, `/metro policy pw.public_housing 2`,
`/metro share agriculture 15`, `/metro stage`, `/metro advance`, `/metro skip 12`. One in-game month = 12,000 ticks.
Until the placement bridge exists, `autoPlace = true` so finished buildings count immediately.

## Key design rules (see docs/ARCHITECTURE.md)

1. NeoForge, with the simulation in a Minecraft-free Java package so it can be tested and tuned quickly.
2. Citizens are a statistical sample plus aggregates; only nearby sampled citizens should ever become entities.
3. A policy must cost money, be suspended if unfunded, and change capacity or modifiers that the economy actually uses.
4. Development stages raise every building's tier; the world layer rebuilds them from `type/tN` templates.

## Known balance issues

- Reserves pile up in a well-run city unless the player raises the monthly budget; no sink yet.
- Pollution/health margins in the neglect test are small (saturation caps factory building).
- Policy payment order inside a department is file order, not player priority.
