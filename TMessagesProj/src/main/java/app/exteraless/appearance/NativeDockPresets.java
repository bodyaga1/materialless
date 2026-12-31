package app.exteraless.appearance;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Theme-following dock appearances which leave navigation and user interaction preferences intact. */
public final class NativeDockPresets {
    private NativeDockPresets() {}

    public static final class Preset {
        public final String id;
        public final String ru;
        public final String en;
        public final String descriptionRu;
        public final String descriptionEn;
        public final Map<String, Object> values;

        private Preset(String id, String ru, String en, String descriptionRu,
                       String descriptionEn, Object... overrides) {
            this.id = id;
            this.ru = ru;
            this.en = en;
            this.descriptionRu = descriptionRu;
            this.descriptionEn = descriptionEn;
            Map<String, Object> settings = new LinkedHashMap<>(BASE);
            settings.putAll(entries(overrides));
            this.values = Collections.unmodifiableMap(FloatingDockConfig.clean(settings));
        }

        public String title() {
            return FloatingDockConfig.tr(ru, en);
        }

        public String description() {
            return FloatingDockConfig.tr(descriptionRu, descriptionEn);
        }

        public void apply() {
            FloatingDockConfig.apply(values);
        }

        public Map<String, Object> preview() {
            return FloatingDockConfig.merged(values);
        }

        public boolean matches(Map<String, Object> settings) {
            return settings != null && settings.entrySet().containsAll(values.entrySet());
        }
    }

    // A complete, intentionally limited appearance layer. Switching designs cannot
    // inherit a gradient, tint or border from the previously selected design.
    // Color roles stay empty so the regular renderer resolves the current theme.
    // Indexed legacy presets retain their existing wire values; these are custom appearances.
    private static final Map<String, Object> BASE = Collections.unmodifiableMap(entries(
            "width_dp", 352, "height_dp", 66, "elevation", 3,
            "bar_color", "", "accent_color", "", "tint", 0,
            "bar_color_end", "", "bar_gradient", 0, "bar_radius", 24,
            "indicator_radius", 0, "bar_opacity", 100, "border_width", 0,
            "border_color", "", "indicator_color", "", "inactive_color", "",
            "auto_contrast", true, "indicator_style", 0, "indicator_inset", 8,
            "indicator_weight", 3, "indicator_opacity", 100, "indicator_length", 24,
            "icon_scale", 100, "icon_lift", 0, "label_weight", 1,
            "label_font", 0, "label_tracking", 0, "label_gap", 6,
            "bar_padding", 6, "button_gap", 0, "style_preset", 0));

    private static Map<String, Object> entries(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    public static final List<Preset> ALL = List.of(
            new Preset("monolith", "Монолит", "Monolith",
                    "Строгая панель, прямые силуэты и крупная активная плашка",
                    "Architectural frame with a substantial, squared active tile",
                    "width_dp", 376, "height_dp", 62, "bar_radius", 10,
                    "indicator_radius", 8, "indicator_inset", 6, "border_width", 1,
                    "elevation", 0, "icon_scale", 104, "label_weight", 2,
                    "label_tracking", 1, "bar_padding", 4, "button_gap", 3),
            new Preset("pebble", "Галька", "Pebble",
                    "Объёмная гладкая капсула, мягкая плашка и тональный перелив",
                    "Rounded floating capsule, soft active pill and tonal sheen",
                    "width_dp", 352, "height_dp", 76, "bar_radius", 38,
                    "indicator_radius", 0, "indicator_inset", 10, "tint", 4,
                    "bar_gradient", 2, "elevation", 8, "icon_scale", 110,
                    "label_font", 1, "label_weight", 1, "bar_padding", 8,
                    "button_gap", 2, "label_gap", 8),
            new Preset("aperture", "Апертура", "Aperture",
                    "Чистая рамка и контурная карточка выбранного раздела",
                    "Clean frame with an outlined, squared active card",
                    "width_dp", 342, "height_dp", 68, "bar_radius", 26,
                    "indicator_style", 1, "indicator_radius", 12, "indicator_inset", 8,
                    "indicator_weight", 2, "border_width", 1, "elevation", 1,
                    "icon_scale", 106, "label_weight", 1, "label_tracking", 2,
                    "bar_padding", 6, "button_gap", 2),
            new Preset("halo", "Ореол", "Halo",
                    "Высокая капсула, круглый обводящий акцент и свободное пространство",
                    "Tall capsule with a rounded halo around the active section",
                    "width_dp", 364, "height_dp", 76, "bar_radius", 36,
                    "indicator_style", 1, "indicator_radius", 0, "indicator_inset", 12,
                    "indicator_weight", 3, "border_width", 1, "tint", 6,
                    "bar_gradient", 3, "elevation", 4, "icon_scale", 104,
                    "label_font", 1, "label_gap", 8, "bar_padding", 8, "button_gap", 3),
            new Preset("horizon", "Горизонт", "Horizon",
                    "Низкая широкая панель с тонкой линией под выбранным разделом",
                    "Low, wide bar with a fine underline beneath the active section",
                    "width_dp", 396, "height_dp", 58, "bar_radius", 14,
                    "indicator_style", 2, "indicator_inset", 4, "indicator_weight", 2,
                    "indicator_length", 44, "elevation", 0, "icon_scale", 104,
                    "label_weight", 0, "label_tracking", 3, "label_gap", 8,
                    "bar_padding", 4, "button_gap", 1),
            new Preset("beacon", "Маяк", "Beacon",
                    "Плотная капсула, приподнятая активная иконка и круглый маркер снизу",
                    "Compact capsule with a lifted active icon and a dot below",
                    "width_dp", 328, "height_dp", 70, "bar_radius", 34,
                    "indicator_style", 3, "indicator_radius", 0, "indicator_inset", 5,
                    "indicator_weight", 5, "elevation", 5, "icon_scale", 106,
                    "icon_lift", 2, "label_font", 1, "label_gap", 5,
                    "bar_padding", 4),
            new Preset("canopy", "Навес", "Canopy",
                    "Многослойная тональная панель с акцентом над активной иконкой",
                    "Tonal panel with a top-edge selection mark",
                    "width_dp", 384, "height_dp", 66, "bar_radius", 22,
                    "indicator_style", 4, "indicator_inset", 6, "indicator_weight", 3,
                    "indicator_length", 34, "tint", 6, "bar_gradient", 3,
                    "elevation", 5, "border_width", 1, "icon_scale", 108,
                    "label_weight", 2, "label_gap", 7, "bar_padding", 6, "button_gap", 2),
            new Preset("port", "Порт", "Port",
                    "Лаконичная панель с вертикальным маркером у края раздела",
                    "Low-profile panel with an edge-aligned vertical selection mark",
                    "width_dp", 368, "height_dp", 62, "bar_radius", 14,
                    "indicator_style", 5, "indicator_inset", 5, "indicator_weight", 3,
                    "indicator_length", 28, "border_width", 1, "elevation", 0,
                    "icon_scale", 104, "label_font", 2, "label_weight", 0,
                    "label_tracking", 2, "label_gap", 7, "bar_padding", 5, "button_gap", 4),
            new Preset("inlay", "Инкрустация", "Inlay",
                    "Плоский корпус с тонким контуром и узкой внутренней капсулой",
                    "Flat, finely framed body with a slender inset active pill",
                    "width_dp", 344, "height_dp", 60, "bar_radius", 16,
                    "indicator_radius", 0, "indicator_inset", 10, "border_width", 1,
                    "elevation", 2, "icon_scale", 104, "label_font", 0,
                    "label_weight", 1, "label_gap", 5, "bar_padding", 5, "button_gap", 2),
            new Preset("ribbon", "Лента", "Ribbon",
                    "Мягкий градиент, крупная нижняя метка и округлые края",
                    "Soft horizontal gradient with a broad bottom selection ribbon",
                    "width_dp", 360, "height_dp", 68, "bar_radius", 30,
                    "indicator_style", 2, "indicator_radius", 0, "indicator_inset", 6,
                    "indicator_weight", 5, "indicator_length", 40, "tint", 3,
                    "bar_gradient", 1, "border_width", 1, "elevation", 4,
                    "icon_scale", 108, "label_font", 1, "label_tracking", 1,
                    "label_gap", 7, "bar_padding", 7, "button_gap", 2));

    public static Preset find(String id) {
        for (Preset preset : ALL) {
            if (preset.id.equals(id)) return preset;
        }
        return null;
    }
}
