package com.panda.inventorybuttons;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class InventoryButtons {
	public static final Logger LOGGER = LoggerFactory.getLogger("InventoryButtons");

	private static final Path BASE_DIR = FabricLoader.getInstance().getConfigDir().resolve("inventorybuttons");
	private static final Path CONFIG_PATH = BASE_DIR.resolve("invbuttons.json");
	private static final Path PROFILES_DIR = BASE_DIR.resolve("profiles");

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static InventoryButtons instance = new InventoryButtons();

	public boolean enabled = true;
	public boolean showTooltips = true;
	public boolean gridSnap = false;
	public boolean hideInCreative = false;

	public List<CustomButtonData> buttons = new ArrayList<>();

	public static final Map<String, Identifier> CUSTOM_TEXTURES = new LinkedHashMap<>();
	static {
		registerCustom("baubles ring", "baubles");
		registerCustom("baubles gold ring", "baubles_gold");
		registerCustom("cross x", "cross");
		registerCustom("green check mark", "green_check");
		registerCustom("white check mark", "white_check");
		registerCustom("question mark help", "question");
		registerCustom("settings cog config", "settings");
		registerCustom("accessory ring", "accessory");
		registerCustom("accessory ring gold", "accessory_gold");
		registerCustom("armor chestplate", "armor");
		registerCustom("armor gold chestplate", "armor_gold");
		registerCustom("pet cat", "pet");
		registerCustom("pet cat gold", "pet_gold");
		registerCustom("skyblock menu", "skyblock_menu");
		registerCustom("recipe book", "recipe");
		registerCustom("search glass", "search");
	}

	private static void registerCustom(String name, String fileName) {
		CUSTOM_TEXTURES.put(name, Identifier.fromNamespaceAndPath("inventorybuttons", "textures/icons/custom/" + fileName + ".png"));
	}

	public static class CustomButtonData {
		public int x, y;
		public String command;
		public String itemId;
		public int backgroundIndex = 0;
		public boolean anchorRight = false;
		public boolean anchorBottom = false;

		public CustomButtonData(int x, int y, String cmd, String item) {
			this.x = x; this.y = y; this.command = cmd; this.itemId = item;
		}

		public ItemStack getItemStack() {
			if (itemId == null || itemId.isEmpty()) return ItemStack.EMPTY;
			if (itemId.startsWith("skull:")) return getSkullStack(itemId);
			try {
				if (!itemId.contains(":")) return ItemStack.EMPTY;
				return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(itemId)));
			} catch (Exception e) { return ItemStack.EMPTY; }
		}

		public static ItemStack getSkullStack(String skullStr) {
			ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
			try {
				String textureValue = normalizeSkullTexture(skullStr);
				if (textureValue == null || textureValue.isEmpty()) return stack;

				Object profileProperties = createProfileProperties(textureValue);
				UUID stableId = UUID.nameUUIDFromBytes(textureValue.getBytes(StandardCharsets.UTF_8));
				Object gameProfile = createGameProfile(stableId, "InventoryButtons", profileProperties, textureValue);
				Object resolvableProfile = createResolvableProfile(gameProfile);
				if (resolvableProfile == null) return stack;

				setItemStackProfileComponent(stack, resolvableProfile);
			} catch (Throwable t) {
				LOGGER.warn("Failed to create textured skull icon for Inventory Buttons; falling back to PLAYER_HEAD", t);
			}
			return stack;
		}

		private static String normalizeSkullTexture(String skullStr) {
			if (skullStr == null) return null;
			String raw = skullStr.trim();
			if (raw.startsWith("skull:")) raw = raw.substring("skull:".length()).trim();
			if (raw.isEmpty()) return null;

			// Already a modern base64 texture payload.
			try {
				String decoded = new String(Base64.getDecoder().decode(raw), StandardCharsets.UTF_8);
				if (decoded.contains("textures") && decoded.contains("SKIN")) return raw;
			} catch (IllegalArgumentException ignored) {}

			String url;
			if (raw.startsWith("http://") || raw.startsWith("https://")) {
				url = raw;
			} else {
				// The editor/Hypixel list stores only the textures.minecraft.net hash.
				String hash = raw;
				int slash = Math.max(hash.lastIndexOf('/'), hash.lastIndexOf('\\'));
				if (slash >= 0 && slash + 1 < hash.length()) hash = hash.substring(slash + 1);
				url = "http://textures.minecraft.net/texture/" + hash;
			}

			String json = "{\"textures\":{\"SKIN\":{\"url\":\"" + url + "\"}}}";
			return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
		}

		private static Object createProfileProperties(String textureValue) throws Exception {
			Class<?> propertyMapClass = Class.forName("com.mojang.authlib.properties.PropertyMap");
			Object textureProperty = createTextureProperty(textureValue);

			// Older authlib exposed a mutable no-arg PropertyMap.
			try {
				java.lang.reflect.Constructor<?> ctor = propertyMapClass.getDeclaredConstructor();
				ctor.setAccessible(true);
				Object propertyMap = ctor.newInstance();
				addTexturePropertyToMap(propertyMap, textureValue);
				return propertyMap;
			} catch (Throwable ignored) {}

			// Newer authlib may expose static factories.
			for (java.lang.reflect.Method method : propertyMapClass.getDeclaredMethods()) {
				if (!java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
				if (!propertyMapClass.isAssignableFrom(method.getReturnType())) continue;
				try {
					method.setAccessible(true);
					Object[] args = buildArgsForTypes(method.getParameterTypes(), textureProperty);
					if (args == null) continue;
					Object propertyMap = method.invoke(null, args);
					try { addTexturePropertyToMap(propertyMap, textureValue); } catch (Throwable ignored) {}
					return propertyMap;
				} catch (Throwable ignored) {}
			}

			// 26.1.2 authlib does not have a no-arg PropertyMap constructor. Try every declared constructor
			// and feed it either a Map or a Guava Multimap containing the textures property.
			for (java.lang.reflect.Constructor<?> ctor : propertyMapClass.getDeclaredConstructors()) {
				try {
					ctor.setAccessible(true);
					Object[] args = buildArgsForTypes(ctor.getParameterTypes(), textureProperty);
					if (args == null) continue;
					Object propertyMap = ctor.newInstance(args);
					try { addTexturePropertyToMap(propertyMap, textureValue); } catch (Throwable ignored) {}
					return propertyMap;
				} catch (Throwable ignored) {}
			}

			throw new NoSuchMethodException("Unable to construct PropertyMap. Constructors: " + describeConstructors(propertyMapClass));
		}

		private static Object[] buildArgsForTypes(Class<?>[] types, Object textureProperty) throws Exception {
			Object[] args = new Object[types.length];
			for (int i = 0; i < types.length; i++) {
				Object arg = buildArgForType(types[i], textureProperty);
				if (arg == null && types[i].isPrimitive()) return null;
				if (arg == UNSUPPORTED_ARG) return null;
				args[i] = arg;
			}
			return args;
		}

		private static final Object UNSUPPORTED_ARG = new Object();

		private static Object buildArgForType(Class<?> type, Object textureProperty) throws Exception {
			if (java.util.Map.class.isAssignableFrom(type)) {
				Map<String, Collection<Object>> map = new LinkedHashMap<>();
				map.put("textures", new ArrayList<>(Collections.singletonList(textureProperty)));
				return map;
			}
			if (java.util.Collection.class.isAssignableFrom(type)) {
				return new ArrayList<>(Collections.singletonList(textureProperty));
			}
			if (type.isArray() && type.getComponentType().isAssignableFrom(textureProperty.getClass())) {
				Object arr = java.lang.reflect.Array.newInstance(type.getComponentType(), 1);
				java.lang.reflect.Array.set(arr, 0, textureProperty);
				return arr;
			}
			if (type.getName().equals("com.google.common.collect.Multimap") || type.getName().endsWith("Multimap")) {
				Object multimap = createGuavaMultimap();
				if (multimap == null) return UNSUPPORTED_ARG;
				for (java.lang.reflect.Method m : multimap.getClass().getMethods()) {
					if (m.getName().equals("put") && m.getParameterCount() == 2) {
						m.invoke(multimap, "textures", textureProperty);
						return multimap;
					}
				}
				return UNSUPPORTED_ARG;
			}
			if (type == boolean.class) return Boolean.FALSE;
			if (type == int.class) return 0;
			if (type == long.class) return 0L;
			if (type == String.class) return "textures";
			if (!type.isPrimitive()) return null;
			return UNSUPPORTED_ARG;
		}

		private static Object createGuavaMultimap() {
			String[] factories = {
					"com.google.common.collect.ArrayListMultimap",
					"com.google.common.collect.HashMultimap",
					"com.google.common.collect.LinkedHashMultimap"
			};
			for (String factory : factories) {
				try {
					Class<?> cls = Class.forName(factory);
					java.lang.reflect.Method create = cls.getMethod("create");
					return create.invoke(null);
				} catch (Throwable ignored) {}
			}
			return null;
		}

		private static String describeConstructors(Class<?> cls) {
			StringBuilder sb = new StringBuilder();
			for (java.lang.reflect.Constructor<?> c : cls.getDeclaredConstructors()) {
				sb.append(c.toString()).append("; ");
			}
			return sb.toString();
		}

		private static Object createTextureProperty(String textureValue) throws Exception {
			Class<?> propertyClass = Class.forName("com.mojang.authlib.properties.Property");
			try {
				return propertyClass.getConstructor(String.class, String.class).newInstance("textures", textureValue);
			} catch (NoSuchMethodException ignored) {}
			try {
				return propertyClass.getConstructor(String.class, String.class, String.class).newInstance("textures", textureValue, null);
			} catch (NoSuchMethodException ignored) {}
			throw new NoSuchMethodException("Property constructor not found");
		}

		private static Object createResolvableProfile(Object gameProfile) throws Exception {
			Class<?> resolvableProfileClass = Class.forName("net.minecraft.world.item.component.ResolvableProfile");
			Class<?> gameProfileClass = Class.forName("com.mojang.authlib.GameProfile");

			// 1.21.11/26.1.2 exposes public static createResolved(GameProfile), also known in older mappings as ofStatic.
			for (String name : new String[] {"createResolved", "ofStatic", "method_73307", "a"}) {
				try {
					java.lang.reflect.Method method = resolvableProfileClass.getDeclaredMethod(name, gameProfileClass);
					if (!java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
					method.setAccessible(true);
					Object result = method.invoke(null, gameProfile);
					if (result != null) return result;
				} catch (Throwable ignored) {}
			}

			// Fallback: find any static one-arg method accepting GameProfile and returning ResolvableProfile.
			for (java.lang.reflect.Method method : resolvableProfileClass.getDeclaredMethods()) {
				try {
					if (!java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
					if (!resolvableProfileClass.isAssignableFrom(method.getReturnType())) continue;
					Class<?>[] params = method.getParameterTypes();
					if (params.length != 1 || !params[0].isAssignableFrom(gameProfileClass)) continue;
					method.setAccessible(true);
					Object result = method.invoke(null, gameProfile);
					if (result != null) return result;
				} catch (Throwable ignored) {}
			}

			return null;
		}

		private static Object createGameProfile(UUID id, String name, Object propertyMap, String textureValue) throws Exception {
			Class<?> gameProfileClass = Class.forName("com.mojang.authlib.GameProfile");
			try {
				java.lang.reflect.Constructor<?> ctor = gameProfileClass.getDeclaredConstructor(UUID.class, String.class, propertyMap.getClass());
				ctor.setAccessible(true);
				return ctor.newInstance(id, name, propertyMap);
			} catch (NoSuchMethodException ignored) {}

			for (java.lang.reflect.Constructor<?> ctor : gameProfileClass.getDeclaredConstructors()) {
				Class<?>[] params = ctor.getParameterTypes();
				if (params.length == 3 && params[0] == UUID.class && params[1] == String.class && params[2].isAssignableFrom(propertyMap.getClass())) {
					ctor.setAccessible(true);
					return ctor.newInstance(id, name, propertyMap);
				}
			}

			Object profile = gameProfileClass.getDeclaredConstructor(UUID.class, String.class).newInstance(id, name);
			try {
				Object targetMap = gameProfileClass.getMethod("getProperties").invoke(profile);
				addTexturePropertyToMap(targetMap, textureValue);
				return profile;
			} catch (NoSuchMethodException ignored) {}
			try {
				Object targetMap = gameProfileClass.getMethod("properties").invoke(profile);
				addTexturePropertyToMap(targetMap, textureValue);
				return profile;
			} catch (NoSuchMethodException ignored) {}
			return profile;
		}

		private static void addTexturePropertyToMap(Object targetMap, String textureValue) throws Exception {
			Object textureProperty = createTextureProperty(textureValue);
			for (java.lang.reflect.Method method : targetMap.getClass().getMethods()) {
				if (method.getName().equals("put") && method.getParameterCount() == 2) {
					method.setAccessible(true);
					method.invoke(targetMap, "textures", textureProperty);
					return;
				}
			}
			for (java.lang.reflect.Method method : targetMap.getClass().getDeclaredMethods()) {
				if (method.getName().equals("put") && method.getParameterCount() == 2) {
					method.setAccessible(true);
					method.invoke(targetMap, "textures", textureProperty);
					return;
				}
			}
			throw new NoSuchMethodException("PropertyMap#put(String, Property)");
		}

		private static void setItemStackProfileComponent(ItemStack stack, Object resolvableProfile) throws Exception {
			Class<?> dataComponentsClass = Class.forName("net.minecraft.core.component.DataComponents");
			Object profileComponentType = dataComponentsClass.getField("PROFILE").get(null);
			for (java.lang.reflect.Method method : stack.getClass().getMethods()) {
				if (!method.getName().equals("set") || method.getParameterCount() != 2) continue;
				Class<?> firstParam = method.getParameterTypes()[0];
				if (firstParam.isAssignableFrom(profileComponentType.getClass())) {
					method.invoke(stack, profileComponentType, resolvableProfile);
					return;
				}
			}
			throw new NoSuchMethodException("ItemStack#set(DataComponentType, Object)");
		}
	}

	public static void load() {
		if (Files.exists(CONFIG_PATH)) {
			try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
				instance = GSON.fromJson(reader, InventoryButtons.class);
			} catch (IOException e) {
				LOGGER.error("Failed to load config", e);
			}
		} else { save(); }
	}

	public static void save() {
		try {
			if (!Files.exists(BASE_DIR)) Files.createDirectories(BASE_DIR);
			try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
				GSON.toJson(instance, writer);
			}
		} catch (IOException e) {
			LOGGER.error("Failed to save config", e);
		}
	}

	public static void saveProfile(String name) {
		try {
			if (!Files.exists(PROFILES_DIR)) Files.createDirectories(PROFILES_DIR);
			Path profilePath = PROFILES_DIR.resolve(name + ".json");
			try (Writer writer = Files.newBufferedWriter(profilePath)) {
				GSON.toJson(instance.buttons, writer);
			}
		} catch (IOException e) {
			LOGGER.error("Failed to save profile: " + name, e);
		}
	}

	public static void loadProfile(String name) {
		try {
			Path profilePath = PROFILES_DIR.resolve(name + ".json");
			if (Files.exists(profilePath)) {
				try (Reader reader = Files.newBufferedReader(profilePath)) {
					@SuppressWarnings("unchecked")
					List<CustomButtonData> loaded = (List<CustomButtonData>) GSON.fromJson(reader, new TypeToken<List<CustomButtonData>>(){}.getType());
					if (loaded != null) {
						instance.buttons = loaded;
						save();
					}
				}
			}
		} catch (IOException e) {
			LOGGER.error("Failed to load profile: " + name, e);
		}
	}

	public static void deleteProfile(String name) {
		try {
			Path profilePath = PROFILES_DIR.resolve(name + ".json");
			Files.deleteIfExists(profilePath);
		} catch (IOException e) {
			LOGGER.error("Failed to delete profile: " + name, e);
		}
	}

	public static List<String> getProfileNames() {
		if (!Files.exists(PROFILES_DIR)) return Collections.emptyList();
		try (Stream<Path> stream = Files.list(PROFILES_DIR)) {
			return stream
					.filter(file -> !Files.isDirectory(file) && file.getFileName().toString().endsWith(".json"))
					.map(file -> file.getFileName().toString().replace(".json", ""))
					.collect(Collectors.toList());
		} catch (IOException e) {
			LOGGER.error("Failed to list profiles", e);
			return Collections.emptyList();
		}
	}
}