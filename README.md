# Leafbyte Interactive Artefacts Mod

A Fabric mod bringing the Crown and Staff artefacts to Minecraft Java Edition 26.3.

## Project status

This is the initial foundation. It registers distinct mod items for the Crown and Staff and implements the first pass of their core passive and active behaviours. Pedestal persistence, global uniqueness/claim restoration, the admin command suite, configurable cooldown/damage values, and protected-area integration remain follow-up work and are not represented as complete.

## Requirements

- Minecraft Java Edition 26.3
- Fabric Loader 0.20.1 or newer
- Fabric API 0.169.0+26.3
- Java 25
- Gradle 9.8.2

## Build

```bash
gradle build
```

The remapped mod JAR is generated in `build/libs/`.

## Install

Install Fabric Loader and Fabric API for Minecraft 26.3 on the server. Put the built JAR in the server's `mods` directory. Clients connecting to the server should also install the mod because the Crown and Staff are registered custom items.

## Registered artefacts

- `leafbyte_artefacts:crown`: a genuine custom item with a Netherite Helmet placeholder appearance and head-slot equip support.
- `leafbyte_artefacts:staff`: a genuine custom item with a Blaze Rod placeholder appearance.

The placeholder item models are data assets. Replacing them later does not change the registered item IDs or Java ability classes.

## Initial behaviour

- Wearing the Crown grants flight in Survival/Adventure, Resistance III, Fire Resistance, Slow Falling and Regeneration II.
- Holding the Staff in either hand grants Fire Resistance.
- Right-clicking the Staff launches a large fireball.
- Sneak + right-click summons primed TNT.
- Hitting a living entity with the Staff applies lightning damage; sneak-hitting drains health and heals the wielder. When the attack ability is cooling down, the hit applies knockback.

## Architecture

- `item/ModItems`: custom item registration and stable item IDs.
- `item/CrownItem` and `item/StaffItem`: item-specific behaviour.
- `system/CrownHandler`: server-authoritative Crown passive effects and flight restoration.
- `system/StaffHandler`: server-authoritative Staff passive effects.
- `LeafbyteArtefacts`: mod entrypoint and server tick wiring.

## Important notes

The initial ability pass is not yet feature-complete with the Paper plugin. The current vanilla large-fireball and TNT entities retain vanilla explosion behaviour; block-protection parity and caster-immunity need dedicated custom explosion handling before public-server deployment. Do not install this build on a live world without a backup and a multiplayer test.

The Paper plugin repository is reference-only and is not a dependency of this project.
