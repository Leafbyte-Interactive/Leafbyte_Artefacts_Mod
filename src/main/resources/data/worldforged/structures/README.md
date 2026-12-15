# Worldforged structure templates

The mod loads these saved structure templates:

- `staff.nbt` as `worldforged:staff`
- `crown.nbt` as `worldforged:crown`

The source files were supplied as `STAFF.nbt` and `CROWN.nbt`; they are stored with lowercase resource names because Minecraft resource identifiers use lowercase paths.

The temporary Forge is generated in code at world spawn until `FORGE.nbt` is available.

Each structure is centred approximately 2,500 blocks from world spawn along the X axis, on opposite sides. Its placement height is sampled independently from the local terrain.
