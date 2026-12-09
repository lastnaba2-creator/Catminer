# CatMinerPlugin

Server-side Paper plugin (1.20.x). Punch or mine with an empty hand and everyone
nearby sees a cat in your place, lunging and bobbing its head with every punch. No client mods or resource packs needed.
Original code; it does not use any files from the Forge "Cat Miner" mod.

## Build
Needs Java 17 and Maven:    mvn package      ->  target/CatMinerPlugin.jar
No setup? Push this folder to a GitHub repo, open the Actions tab, run
"Build plugin", and download the CatMinerPlugin artifact (the jar).

## Install on Aternos
Software: Paper 1.20.1 (or 1.20.x). Open the Plugins tab, upload the jar, restart.

## Use
- Punch with an empty hand (air or blocks) to become a cat.
- /catminer toggle  - turn the effect off/on for yourself
- /catminer reload  - reload config (op, permission catminer.reload)
- Config: plugins/CatMinerPlugin/config.yml
