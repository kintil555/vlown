package dev.vlown.oreui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.vlown.Config;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The settings shown by the Ore UI page. Mirrors the module list of the vanilla style settings screen. */
final class OreUiSchema {
	/** One setting: a boolean toggle or an int slider bound to a public field of {@link Config}. */
	record Control(String key, String label, boolean toggle, int min, int max, boolean mesh) {
	}

	record Module(String name, String note, List<Control> controls) {
	}

	private static Control t(String key, String label, boolean mesh) {
		return new Control(key, label, true, 0, 1, mesh);
	}

	private static Control s(String key, String label, int min, int max, boolean mesh) {
		return new Control(key, label, false, min, max, mesh);
	}

	static final List<Module> MODULES = List.of(
			new Module("Water", null, List.of(t("toonWater", "Toon water", true), s("ditherSize", "Dither size", 1, 8, false))),
			new Module("Shore foam", null, List.of(t("foam", "Edge foam", true), s("foamWidth", "Width (0 = thin)", 0, 3, false))),
			new Module("Swim waves", null, List.of(t("interaction", "Water interaction", false))),
			new Module("Spray", null, List.of(t("spray", "Water spray", false), s("sprayAmount", "Amount", 1, 10, false))),
			new Module("Leaves", "Wind strength and speed are shared with plants.", List.of(t("leafSway", "Leaf sway", true),
					s("leafStrength", "Wind strength", 0, 15, true), s("leafSpeed", "Wind speed", 0, 15, true))),
			new Module("Plants", "Wind strength and speed are shared with leaves.", List.of(t("plantSway", "Plants and hanging", true),
					s("leafStrength", "Wind strength", 0, 15, true), s("leafSpeed", "Wind speed", 0, 15, true))),
			new Module("Cave fog", null, List.of(t("caveDust", "Cave fog", false), s("caveDustAmount", "Amount", 1, 10, false))),
			new Module("Snow on mobs", null, List.of(t("entitySnow", "Snow on mobs and player", false))),
			new Module("Falling leaves", null, List.of(t("fallingLeaves", "Falling leaves", false),
					s("fallingLeafAmount", "Amount", 1, 10, false), t("leavesOnPlayer", "Leaves on player", false))),
			new Module("Clouds", null, List.of(t("ghibliClouds", "Ghibli clouds", false), s("cloudAmount", "Amount", 1, 10, false),
					s("cloudSize", "Size", 1, 10, false), s("cloudPixel", "Cube size", 1, 8, false), s("cloudGrid", "Pixel grid", 1, 8, false),
					s("cloudBands", "Shade bands", 2, 6, false), s("cloudSoftness", "Band smoothness", 1, 10, false))),
			new Module("Biome color", null, List.of(t("biomeFoam", "Biome foam", false), t("biomeSky", "Biome sky and fog", false),
					s("biomeSkyAmount", "Sky amount", 1, 10, false), s("hazeAmount", "Haze", 0, 10, false))),
			new Module("Ground fog", null, List.of(t("groundFog", "Ground fog", false), s("groundFogAmount", "Amount", 1, 10, false))),
			new Module("Trees", null, List.of(t("treeAo", "Tree ambient occlusion", true))),
			new Module("Rim light", null, List.of(t("rim", "Rim light", false), s("rimStrength", "Strength", 1, 10, false),
					s("rimWidth", "Width", 1, 10, false))),
			new Module("Bloom", "The glow editor is only in the standard screen (turn the experimental engine off).",
					List.of(t("bloom", "Block bloom", true), s("bloomStrength", "Strength", 1, 10, false))),
			new Module("Breeze", null, List.of(t("gusts", "Breeze lines", false), s("gustCount", "Amount", 1, 20, false),
					s("gustLength", "Length", 1, 10, false), s("gustOpacity", "Opacity", 1, 10, false))),
			new Module("Experimental", "Turn this off to go back to the standard screen next time you open settings.",
					List.of(t("oreUiEngine", "Ore UI engine (MCEF)", false))));

	private static final Map<String, Control> BY_KEY = new HashMap<>();

	static {
		for (Module module : MODULES) {
			for (Control control : module.controls()) {
				BY_KEY.put(control.key(), control);
			}
		}
	}

	private OreUiSchema() {
	}

	static Control control(String key) {
		return BY_KEY.get(key);
	}

	/** Current values read from the config, in the shape the page expects. */
	static JsonObject state() {
		JsonArray modules = new JsonArray();
		for (Module module : MODULES) {
			JsonObject m = new JsonObject();
			m.addProperty("name", module.name());
			if (module.note() != null) {
				m.addProperty("note", module.note());
			}
			JsonArray controls = new JsonArray();
			for (Control c : module.controls()) {
				JsonObject o = new JsonObject();
				o.addProperty("key", c.key());
				o.addProperty("label", c.label());
				o.addProperty("type", c.toggle() ? "toggle" : "slider");
				o.addProperty("min", c.min());
				o.addProperty("max", c.max());
				try {
					Field field = Config.class.getField(c.key());
					if (c.toggle()) {
						o.addProperty("value", field.getBoolean(Config.get()));
					} else {
						o.addProperty("value", field.getInt(Config.get()));
					}
				} catch (ReflectiveOperationException e) {
					throw new IllegalStateException("Unknown config field " + c.key(), e);
				}
				controls.add(o);
			}
			m.add("controls", controls);
			modules.add(m);
		}
		JsonObject root = new JsonObject();
		root.add("modules", modules);
		return root;
	}

	/** Applies a value from the page. Returns whether the setting changes chunk meshes. */
	static boolean apply(String key, int value) {
		Control control = BY_KEY.get(key);
		if (control == null) {
			throw new IllegalArgumentException("Unknown setting " + key);
		}
		try {
			Field field = Config.class.getField(key);
			if (control.toggle()) {
				field.setBoolean(Config.get(), value != 0);
			} else {
				field.setInt(Config.get(), Math.clamp(value, control.min(), control.max()));
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Unknown config field " + key, e);
		}
		return control.mesh();
	}
}
