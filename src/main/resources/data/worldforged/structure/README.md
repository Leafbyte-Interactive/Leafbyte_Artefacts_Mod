# Worldforged structure templates

Minecraft 26.3 loads structure templates from this singular resource directory:

`data/worldforged/structure/`

The mod loads these saved structure templates:

- `forge.nbt` as `worldforged:forge`
- `crown.nbt` as `worldforged:crown`
- `staff.nbt` as `worldforged:staff`

All three landmarks are placed once in the Overworld. The Forge is centred on world spawn. The Crown and Staff are centred approximately 2,500 blocks from spawn along opposite directions of the X axis.

Each structure's placement height is sampled independently from the local terrain. Templates with missing or invalid dimensions are retried rather than marked as generated.
