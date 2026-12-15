package com.archipelago.plugins.pulumi.cloud

import com.fasterxml.jackson.databind.ObjectMapper
import com.pulumi.automation.ConfigValue
import org.yaml.snakeyaml.Yaml

/**
 * The `config:` blocks of a Pulumi project's settings files.
 *
 * <p>`Pulumi.<stack>.yaml` is generated per machine *and* per account (D37) and
 * normally carries nothing but the secrets provider, so it can never be the only
 * source: the committed `Pulumi.TEMPLATE.yaml` is the baseline and the per-stack
 * file overrides only what it actually declares. Preferring the per-stack file
 * when it exists silently dropped the template spec on every machine that had to
 * restore its key — which is the normal case on a fresh clone.
 */
final class StackConfig {

    static final String TEMPLATE_FILE = 'Pulumi.TEMPLATE.yaml'

    private static final ObjectMapper JSON = new ObjectMapper()

    private StackConfig() {
    }

    /** `Pulumi.<stack>.yaml` for a stack name. */
    static String perStackFile(String stackName) {
        return "Pulumi.${stackName}.yaml".toString()
    }

    /** The `config:` block of one settings file; empty when absent or unreadable. */
    static Map<String, Object> read(File file) {
        if (file == null || !file.exists()) {
            return new LinkedHashMap<String, Object>()
        }
        Object document
        try {
            document = new Yaml().load(file.getText('UTF-8'))
        } catch (Exception ignored) {
            // A half-written or hand-edited file must not fail the update.
            return new LinkedHashMap<String, Object>()
        }
        if (!(document instanceof Map)) {
            return new LinkedHashMap<String, Object>()
        }
        Object declared = ((Map) document).get('config')
        if (!(declared instanceof Map)) {
            return new LinkedHashMap<String, Object>()
        }
        Map<String, Object> config = new LinkedHashMap<String, Object>()
        ((Map) declared).each { Object key, Object value -> config.put(key.toString(), value) }
        return config
    }

    /** Template baseline first, per-stack overrides second. */
    static Map<String, Object> merge(File template, File perStack) {
        Map<String, Object> merged = new LinkedHashMap<String, Object>(read(template))
        merged.putAll(read(perStack))
        return merged
    }

    /**
     * Pulumi config keys are `project:key`, but the template may write them bare.
     * Qualifying makes a template `network` and the CLI-written
     * `archipelago-environment:network` the same key, so the per-stack override
     * actually wins instead of coexisting as a second entry.
     */
    static Map<String, Object> qualified(Map<String, Object> config, String projectName) {
        Map<String, Object> out = new LinkedHashMap<String, Object>()
        config.each { Object key, Object value ->
            String name = key.toString()
            out.put(name.contains(':') ? name : "${projectName}:${name}".toString(), value)
        }
        return out
    }

    /**
     * A `{secure}` / `{value}` map is Pulumi's envelope; any other map is a
     * structured object and has to reach the program as JSON — `Config.requireObject`
     * parses the raw string with Gson, and treating the map as an envelope wrote
     * `""`, which reads back as "Missing required configuration variable".
     */
    static ConfigValue toConfigValue(Object value) {
        if (value instanceof Map) {
            Map map = (Map) value
            if (isEnvelope(map)) {
                boolean secret = map.containsKey('secure')
                Object raw = secret ? map.get('secure') : map.get('value')
                return new ConfigValue(raw == null ? '' : raw.toString(), secret)
            }
            return new ConfigValue(JSON.writeValueAsString(map), false)
        }
        return new ConfigValue(value == null ? '' : value.toString(), false)
    }

    private static boolean isEnvelope(Map map) {
        if (map == null || map.isEmpty()) {
            return false
        }
        if (map.containsKey('secure')) {
            return true
        }
        return map.containsKey('value') && map.keySet().every { Object key -> key.toString() == 'value' }
    }
}
