package com.skyblockexp.ezboost.diagnostics;

import com.skyblockexp.ezboost.config.EzBoostConfig.Limits;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.bukkit.configuration.ConfigurationSection;

/** Read-only checks of the loaded configuration, including entries skipped by the loader. */
public final class BoostDiagnostics {
    private BoostDiagnostics() {}

    public static List<String> inspect(ConfigurationSection boosts, Limits limits,
                                       Predicate<String> knownEffect, Predicate<String> knownMaterial) {
        List<String> issues = new ArrayList<>();
        if (boosts == null || boosts.getKeys(false).isEmpty()) {
            issues.add("No boosts configured. Add entries under boosts in boosts.yml.");
            return issues;
        }
        for (String key : boosts.getKeys(false)) {
            String prefix = key + ": ";
            ConfigurationSection section = boosts.getConfigurationSection(key);
            if (section == null) {
                issues.add(prefix + "Expected a boost section in boosts.yml.");
                continue;
            }
            String icon = section.getString("icon");
            if (icon != null && !knownMaterial.test(icon)) {
                issues.add(prefix + "Unknown icon '" + icon + "'. Use a Bukkit material name.");
            }
            checkNumber(section, "duration", limits.durationMin(), limits.durationMax(), prefix, issues);
            checkNumber(section, "cooldown", 0, Integer.MAX_VALUE, prefix, issues);
            checkNumber(section, "cost", 0, Double.MAX_VALUE, prefix, issues);
            Object raw = section.get("effects");
            if (!(raw instanceof List<?> effects) || effects.isEmpty()) {
                issues.add(prefix + "Add at least one effects entry with type and amplifier.");
                continue;
            }
            for (Object entry : effects) {
                if (!(entry instanceof Map<?, ?> effect)) {
                    issues.add(prefix + "Each effect must contain type and amplifier.");
                    continue;
                }
                String type = String.valueOf(effect.get("type"));
                if (!knownEffect.test(type)) {
                    issues.add(prefix + "Unknown effect '" + type + "'. Check the potion name or register the custom effect.");
                }
                Object amplifier = effect.get("amplifier");
                if (amplifier != null && (!(amplifier instanceof Number n)
                        || !Double.isFinite(n.doubleValue()) || n.doubleValue() != n.intValue()
                        || n.intValue() < limits.amplifierMin() || n.intValue() > limits.amplifierMax())) {
                    issues.add(prefix + "Set amplifier within limits.yml bounds for " + type + ".");
                }
            }
        }
        return issues;
    }

    private static void checkNumber(ConfigurationSection section, String field, double min, double max,
                                    String prefix, List<String> issues) {
        Object value = section.get(field);
        if (value == null) return;
        if (!(value instanceof Number n) || !Double.isFinite(n.doubleValue())
                || n.doubleValue() < min || n.doubleValue() > max
                || (!field.equals("cost") && n.doubleValue() != n.intValue())) {
            issues.add(prefix + "Set " + field + " to a number within the configured range.");
        }
    }
}
