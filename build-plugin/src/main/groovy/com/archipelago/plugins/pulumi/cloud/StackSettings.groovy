package com.archipelago.plugins.pulumi.cloud

import groovy.json.JsonSlurper
import org.yaml.snakeyaml.Yaml

/**
 * D37: `Pulumi.&lt;stack&gt;.yaml` is generated per machine **and per account** — it
 * carries `encryptedkey`, the stack's data key wrapped by that account's KMS key —
 * so it is never committed.
 *
 * <p>It cannot simply be deleted either: the CLI resolves the secrets provider from
 * that file *before* it reads any state, and without it falls back to `passphrase`
 * (`"passphrase must be set with PULUMI_CONFIG_PASSPHRASE"`). The same block is
 * recorded in the backend itself, in the stack checkpoint
 * (`&lt;prefix&gt;/.pulumi/stacks/&lt;project&gt;/&lt;stack&gt;.json` →
 * `checkpoint.latest.secrets_providers`), so it can be written back locally on any
 * machine that has credentials for that account (D37).
 *
 * <p>Everything here is a pure function of strings and files so it can be asserted
 * without AWS; {@link StateBackendProvider#stackSecretsSettings} does the read.
 */
final class StackSettings {

    /** The CLI needs one of these two keys to resolve a secrets manager. */
    static final String SECRETS_PROVIDER = 'secretsprovider'
    static final String ENCRYPTED_KEY = 'encryptedkey'
    /** Legacy passphrase provider; still restore-able so old stacks keep working. */
    static final String ENCRYPTION_SALT = 'encryptionsalt'
    /** Backend layout of the S3 (DIY) state store. */
    static final String S3_SCHEME = 's3://'
    static final String CHECKPOINT_DIR = '.pulumi/stacks'

    private StackSettings() {
    }

    static boolean isS3(String stateBackend) {
        return stateBackend != null && stateBackend.toLowerCase(Locale.ROOT).startsWith(S3_SCHEME)
    }

    /** Bucket of `s3://<bucket>[/<prefix>][?region=…]`, or null for another scheme. */
    static String bucketOf(String stateBackend) {
        if (!isS3(stateBackend)) {
            return null
        }
        String rest = stateBackend.substring(S3_SCHEME.length())
        int end = rest.length()
        int slash = rest.indexOf('/')
        if (slash >= 0) {
            end = slash
        }
        int query = rest.indexOf('?')
        if (query >= 0 && query < end) {
            end = query
        }
        return rest.substring(0, end)
    }

    /** Optional object prefix inside the bucket (`''` when the URL has none). */
    static String prefixOf(String stateBackend) {
        if (!isS3(stateBackend)) {
            return null
        }
        String rest = stateBackend.substring(S3_SCHEME.length())
        int query = rest.indexOf('?')
        String path = query >= 0 ? rest.substring(0, query) : rest
        int slash = path.indexOf('/')
        if (slash < 0) {
            return ''
        }
        String prefix = path.substring(slash + 1)
        return prefix.endsWith('/') ? prefix.substring(0, prefix.length() - 1) : prefix
    }

    /** Object key of the stack checkpoint, or null when this backend is not restorable. */
    static String checkpointKey(String stateBackend, String projectName, String stackName) {
        if (!isS3(stateBackend) || !projectName || !stackName) {
            return null
        }
        String prefix = prefixOf(stateBackend)
        String base = prefix.isEmpty() ? '' : prefix + '/'
        return "${base}${CHECKPOINT_DIR}/${projectName}/${stackName}.json"
    }

    /**
     * Settings block recorded by the checkpoint, ready to be written to the stack
     * settings file. Empty when the stack does not exist yet, the state carries no
     * `secrets_providers`, or the block is incomplete.
     */
    static Map<String, String> fromCheckpoint(String checkpointJson) {
        Map<String, String> settings = new LinkedHashMap<>()
        if (checkpointJson == null || checkpointJson.trim().isEmpty()) {
            return settings
        }
        Object parsed
        try {
            parsed = new JsonSlurper().parseText(checkpointJson)
        } catch (Exception ignored) {
            return settings
        }
        Object providers = descend(parsed, 'checkpoint', 'latest', 'secrets_providers')
        if (!(providers instanceof Map)) {
            return settings
        }
        Object state = ((Map) providers).get('state')
        if (!(state instanceof Map)) {
            return settings
        }
        Map stateMap = (Map) state
        String type = providers.get('type') == null ? '' : providers.get('type').toString()
        if (type == 'passphrase') {
            String salt = text(stateMap.get('salt'))
            if (salt != null) {
                settings.put(ENCRYPTION_SALT, salt)
            }
            return settings
        }
        String url = text(stateMap.get('url'))
        String key = text(stateMap.get(ENCRYPTED_KEY))
        if (url != null && key != null) {
            settings.put(SECRETS_PROVIDER, url)
            settings.put(ENCRYPTED_KEY, key)
        }
        return settings
    }

    /** True when the file is absent or names no secrets provider the CLI could use. */
    static boolean needsProvider(File stackSettingsFile) {
        if (stackSettingsFile == null || !stackSettingsFile.exists()) {
            return true
        }
        Object document
        try {
            document = new Yaml().load(stackSettingsFile.getText('UTF-8'))
        } catch (Exception ignored) {
            return true
        }
        if (!(document instanceof Map)) {
            return true
        }
        return text(((Map) document).get(SECRETS_PROVIDER)) == null &&
                text(((Map) document).get(ENCRYPTION_SALT)) == null
    }

    /** Appends the settings, preserving any `config:` block already in the file. */
    static void write(File stackSettingsFile, Map<String, String> settings) {
        if (stackSettingsFile == null || settings == null || settings.isEmpty()) {
            return
        }
        StringBuilder text = new StringBuilder()
        if (stackSettingsFile.exists()) {
            String existing = stackSettingsFile.getText('UTF-8')
            text.append(existing)
            if (!existing.isEmpty() && !existing.endsWith('\n')) {
                text.append('\n')
            }
        }
        settings.each { String key, String value -> text.append("${key}: ${value}\n") }
        File parent = stackSettingsFile.parentFile
        if (parent != null) {
            parent.mkdirs()
        }
        stackSettingsFile.setText(text.toString(), 'UTF-8')
    }

    private static Object descend(Object root, String... keys) {
        Object node = root
        for (String key : keys) {
            if (!(node instanceof Map)) {
                return null
            }
            node = ((Map) node).get(key)
        }
        return node
    }

    private static String text(Object value) {
        if (value == null) {
            return null
        }
        String result = value.toString().trim()
        return result.isEmpty() ? null : result
    }
}
