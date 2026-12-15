package io.github.rwx.probe;

/**
 * RWX：全仓唯一的「运行期开关入口」。
 *
 * <p>所有 {@code RWX_*} 开关都必须经本类读取，不允许在业务代码里直接调
 * {@code System.getProperty} / {@code System.getenv}（日志/路径等非开关系统属性除外）。
 *
 * <p>统一来源与优先级（从高到低）：
 * <ol>
 *   <li>系统属性 {@code -Drwx.xxx=...}（PC 临时覆盖，最具体）；</li>
 *   <li>环境变量 {@code RWX_XXX}（PC 启动脚本/台架）；</li>
 *   <li>游戏数据根目录下 {@code rwx-flags.txt} 的 {@code KEY=VALUE}（安卓唯一入口，PC 也可用）；</li>
 *   <li>调用方给的默认值。</li>
 * </ol>
 * 开关文件每行 {@code KEY=VALUE}，{@code #} 开头为注释；读取一次后缓存，改完重启游戏生效。
 * 典型内容：
 * <pre>
 * RWX_PROF=1
 * RWX_ROUTE_CHECK=2
 * RWX_BATCH_QUADS=512
 * RWX_MAP_CELL_PX=768
 * </pre>
 *
 * <p>键名约定：flags 文件键与环境变量同名（全大写下划线 {@code RWX_XXX}）；
 * 系统属性用对应的小驼峰 {@code rwx.xxx}，没有对应属性时传 {@code null}。
 */
public final class RwxFlags {

    private static boolean loaded;
    private static final java.util.HashMap<String, String> VALUES = new java.util.HashMap<String, String>();
    private static int failures;
    private static String sourcePath;

    private RwxFlags() {
    }

    private static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            java.io.File root = io.github.rwx.LegacyAssetBridge.storageRootDir();
            if (root == null) {
                failures++;
                loaded = failures > 5;
                return;
            }
            java.io.File file = new java.io.File(root, "rwx-flags.txt");
            if (!file.isFile()) {
                return;
            }
            sourcePath = file.getAbsolutePath();
            java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(file));
            try {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) {
                        continue;
                    }
                    int eq = line.indexOf('=');
                    if (eq <= 0) {
                        continue;
                    }
                    String key = line.substring(0, eq).trim();
                    String value = line.substring(eq + 1).trim();
                    if (!key.isEmpty()) {
                        VALUES.put(key, value);
                    }
                }
            } finally {
                reader.close();
            }
        } catch (Throwable ignored) {
            // 开关文件读不到不该影响游戏。注意：容器（Koin）还没起来时 storageRootDir 会抛，
            // 这种情况不能把 loaded 卡死；但也不能每帧重试，5 次后放弃。
            failures++;
            loaded = failures > 5;
        }
    }

    /** 取开关文件里的原始值（只看 rwx-flags.txt，不看系统属性/环境变量），没有则返回 null。 */
    public static String get(String key) {
        ensureLoaded();
        return VALUES.get(key);
    }

    /** 开关文件是否已经读到（容器没起来时 return false，调用方可暂缓固化开关值）。 */
    public static boolean isLoaded() {
        ensureLoaded();
        return loaded;
    }

    private static String nonEmpty(String value) {
        if (value == null) {
            return null;
        }
        value = value.trim();
        return value.isEmpty() ? null : value;
    }

    /**
     * 统一取值核心：系统属性 → 环境变量 → 开关文件。
     *
     * @param flagKey  rwx-flags.txt 键名，同时作为环境变量名（{@code RWX_XXX}）
     * @param envName  环境变量名，传 null 表示跳过环境变量
     * @param propName 系统属性名，传 null 表示跳过系统属性
     * @return 第一个非空值（已 trim），都没有返回 null
     */
    public static String lookup(String flagKey, String envName, String propName) {
        if (propName != null) {
            String prop;
            try {
                prop = System.getProperty(propName);
            } catch (Throwable ignored) {
                prop = null;
            }
            String v = nonEmpty(prop);
            if (v != null) {
                return v;
            }
        }
        if (envName != null) {
            String env;
            try {
                env = System.getenv(envName);
            } catch (Throwable ignored) {
                env = null;
            }
            String v = nonEmpty(env);
            if (v != null) {
                return v;
            }
        }
        if (flagKey != null) {
            return nonEmpty(get(flagKey));
        }
        return null;
    }

    /**
     * 取字符串开关值：环境变量 → 开关文件（兼容旧调用，无系统属性）。
     *
     * <p>安卓设不了环境变量（{@code System.getenv} 恒为 null），PC 则可以用环境变量临时覆盖。
     */
    public static String resolve(String key, String envName) {
        return lookup(key, envName, null);
    }

    /**
     * 取字符串开关值：系统属性 → 环境变量 → 开关文件 → 默认值。
     *
     * <p>系统属性放最前：PC 上 {@code -Dxxx=...} 是最直接的调试手段；安卓上无法注入系统属性
     * 与环境变量，只能走 {@code rwx-flags.txt}。键缺失时返回 {@code defaultValue}。
     */
    public static String resolve(String key, String envName, String propName, String propDefault) {
        String value = lookup(key, envName, propName);
        return value != null ? value : propDefault;
    }

    /** 取字符串开关：系统属性 → 环境变量(同名键) → 开关文件(同名键) → 默认值。 */
    public static String getString(String key, String propName, String defaultValue) {
        String value = lookup(key, key, propName);
        return value != null ? value : defaultValue;
    }

    /** 开关是否等于 1 / true（系统属性/环境变量/开关文件任一来源命中即算，传 null 跳过系统属性）。 */
    public static boolean isOn(String key, String propName) {
        String value = lookup(key, key, propName);
        if (value == null) {
            return false;
        }
        return "1".equals(value) || "true".equalsIgnoreCase(value);
    }

    /** 开关是否等于 1 / true（环境变量 → 开关文件）。 */
    public static boolean isOn(String key) {
        return isOn(key, null);
    }

    /** 开关是否开着；键缺失时返回给定的默认值（系统属性 → 环境变量 → 开关文件）。 */
    public static boolean isOnDefault(String key, String propName, boolean defaultValue) {
        String value = lookup(key, key, propName);
        if (value == null) {
            return defaultValue;
        }
        if ("1".equals(value) || "true".equalsIgnoreCase(value)) {
            return true;
        }
        if ("0".equals(value) || "false".equalsIgnoreCase(value)) {
            return false;
        }
        return defaultValue;
    }

    /** 开关是否开着；键缺失时返回给定的默认值（环境变量 → 开关文件）。 */
    public static boolean isOnDefault(String key, boolean defaultValue) {
        return isOnDefault(key, null, defaultValue);
    }

    /** 取整数开关（系统属性 → 环境变量 → 开关文件），缺失或非法返回 fallback，并按 [min,max] 夹紧。 */
    public static int getInt(String key, String propName, int fallback, int min, int max) {
        String value = lookup(key, key, propName);
        if (value == null) {
            return fallback;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
        if (parsed < min) {
            parsed = min;
        }
        if (parsed > max) {
            parsed = max;
        }
        return parsed;
    }

    /** 取整数开关（环境变量 → 开关文件），缺失或非法返回 fallback，并按 [min,max] 夹紧。 */
    public static int getInt(String key, int fallback, int min, int max) {
        return getInt(key, null, fallback, min, max);
    }

    /** 取长整数开关（系统属性 → 环境变量 → 开关文件），缺失或非法返回 fallback，并按 [min,max] 夹紧。 */
    public static long getLong(String key, String propName, long fallback, long min, long max) {
        String value = lookup(key, key, propName);
        if (value == null) {
            return fallback;
        }
        long parsed;
        try {
            parsed = Long.parseLong(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
        if (parsed < min) {
            parsed = min;
        }
        if (parsed > max) {
            parsed = max;
        }
        return parsed;
    }

    /** 取浮点开关（系统属性 → 环境变量 → 开关文件），缺失或非法返回 fallback，并按 [min,max] 夹紧。 */
    public static float getFloat(String key, String propName, float fallback, float min, float max) {
        String value = lookup(key, key, propName);
        if (value == null) {
            return fallback;
        }
        float parsed;
        try {
            parsed = Float.parseFloat(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
        if (parsed < min) {
            parsed = min;
        }
        if (parsed > max) {
            parsed = max;
        }
        return parsed;
    }

    /** 已经处理过开关文件（读到或确认不存在）时返回路径，文件不存在返回空串，尚未尝试返回 null。 */
    public static String loadedFrom() {
        ensureLoaded();
        if (!loaded) {
            return null;
        }
        return sourcePath == null ? "" : sourcePath;
    }
}
