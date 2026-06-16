# Inventory Buttons 26.1.2 v6 skull fix

This build fixes the v5 skull fallback reported in latest.log:

```
NoSuchMethodException: com.mojang.authlib.properties.PropertyMap.<init>()
```

Changes:
- Do not require a no-arg `PropertyMap` constructor.
- Try declared `PropertyMap` constructors/factories with `Map` or Guava `Multimap` payloads.
- Create a `GameProfile` with the texture property, then call `ResolvableProfile.createResolved(GameProfile)` / `ofStatic(GameProfile)` via reflection.
- Preserve the 26.1.2 dependency and Java 25 requirement.
