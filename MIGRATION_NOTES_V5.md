# V5 notes

- Bumped the port metadata to `1.2.0+26.1.2-port`.
- Set the Minecraft dependency predicate to `>=26.1.2 <=26.1.2`.
- Re-enabled textured player-head icons. The mod now converts `skull:<hash>` into a vanilla player_head profile component using `DataComponents.PROFILE` and a `ResolvableProfile` constructed reflectively for 26.1.x API differences.
- Existing configs using `skull:<textures.minecraft.net hash>` should render as textured heads instead of plain Steve/player heads.

If Gradle cannot resolve `minecraft_version=26.1.2`, change it back to `26.1` in `gradle.properties`; the mod metadata/version can still remain `+26.1.2-port`.
