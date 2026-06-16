# Inventory Buttons 26.1 port v4

Best-effort source migration for Minecraft 26.1 / Fabric Loader 0.19.3.

Changes compared with v3:
- Updated GUI render classes to Minecraft 26.1 official API (`GuiGraphicsExtractor`).
- Updated `RenderPipelines` imports to `net.minecraft.client.renderer.RenderPipelines`.
- Updated input handling to the new 26.1 event records (`MouseButtonEvent`, `KeyEvent`, `CharacterEvent`).
- Replaced old `render` overrides with `extractRenderState` overrides.
- Kept the v3 packaging fix so the client source set is included in the jar.
- Disabled custom skull texture profile construction temporarily; skull icons render as plain player heads until the 26.1 profile API is mapped cleanly.
- GitHub Actions workflow now downloads Gradle directly and does not depend on the bundled wrapper jar.

This is still a best-effort source port. If it compiles but crashes at runtime, collect `latest.log` and the crash report.
