package com.corrodinggames.rts.gameFramework.utility;

import com.corrodinggames.rts.game.units.custom.*;
import com.corrodinggames.rts.game.units.custom.condition.resources.Resource;
import com.corrodinggames.rts.game.units.custom.logicBooleans.BooleanParseException;
import com.corrodinggames.rts.game.units.custom.logicBooleans.LogicBoolean;
import com.corrodinggames.rts.game.units.custom.logicBooleans.LogicBooleanLoader;
import com.corrodinggames.rts.game.units.custom.logicBooleans.VariableScope;
import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.Utility;
import com.corrodinggames.rts.gameFramework.local.Locale;
import io.github.rwx.geometry.PointF;
import io.github.rwx.geometry.Rect;
import io.github.rwx.render.canvas.ArgbColor;

import java.io.*;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/* JADX INFO: renamed from: com.corrodinggames.rts.gameFramework.utility.ab */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/gameFramework/utility/ab.class */
public class IniFile {

    /* JADX INFO: renamed from: g */
    private static final Pattern controlCharPattern = Pattern.compile("\\p{C}");

    /* JADX INFO: renamed from: h */
    private static final Pattern sectionPattern = Pattern.compile("\\s*\\[([^]]*)\\]\\s*");

    /* JADX INFO: renamed from: i */
    private static final Pattern keyValuePattern = Pattern.compile("\\s*([^=:]*)(?:=|:)(.*)");

    /* JADX INFO: renamed from: a */
    String fileName;

    /* JADX INFO: renamed from: k */
    private boolean strict;

    /* JADX INFO: renamed from: f */
    public String path;

    /* JADX INFO: renamed from: j */
    private LinkedHashMap<String, LinkedHashMap<String, String>> sections = new LinkedHashMap();

    /* JADX INFO: renamed from: b */
    boolean trackReads = true;

    /* JADX INFO: renamed from: c */
    LinkedHashSet usedKeys = new LinkedHashSet();

    /* JADX INFO: renamed from: d */
    public ArrayList<ConfigKeyValue> duplicateKeys = new ArrayList();

    /* JADX INFO: renamed from: e */
    public ArrayList errors = new ArrayList();

    // ===== RWX：节继承（层叠覆盖） =====
    /**
     * 节继承约定：父节 {@code [core]}，子层节 {@code [core.1]}、{@code [core.2]}…
     * （名字以 {@code .数字} 结尾、且去掉后缀的父节存在）。
     *
     * <p>语义是「层叠覆盖」：逻辑节 {@code core} 的生效内容 = {@code [core]} 的 key，
     * 再按数字顺序叠加 {@code [core.1]}、{@code [core.2]}…（后面的覆盖前面的；
     * {@code [core.1.2]} 排在 {@code [core.1]} 之后、{@code [core.2]} 之前）。
     * 子层节只写差异 key，不单独出现在节枚举/解析器里；所有既有读取入口仍按
     * 逻辑节名读取，自动看到叠加后的结果。`copyFrom` 继续负责整文件复用，两者正交。
     *
     * <p>{@link #sections} 保留原始节表（含子层节）；{@link #rwxResolvedSections}
     * 是按需求值后的生效节表（子层已折叠进逻辑节、子层本身不在这里）。
     */
    private LinkedHashMap<String, LinkedHashMap<String, String>> rwxResolvedSections;
    /** 生效节 key 的来源节名（"逻辑节:key" -> 原始节名），用于调试/未使用 key 报错。 */
    private HashMap<String, String> rwxResolvedOrigin;
    /** 原始节表被 parse/merge/setValue 改动后置脏，下次读取重新求值。 */
    private boolean rwxResolvedDirty = true;

    private LinkedHashMap<String, LinkedHashMap<String, String>> rwxResolvedSections() {
        if (!this.rwxResolvedDirty && this.rwxResolvedSections != null) {
            return this.rwxResolvedSections;
        }
        rwxResolveInheritance();
        return this.rwxResolvedSections;
    }

    /** 生效节 section 里的 key 实际由哪个原始节提供（父节或子层节）；未定义返回 null。 */
    public String rwxOriginOf(String section, String key) {
        rwxResolvedSections();
        return this.rwxResolvedOrigin == null ? null : this.rwxResolvedOrigin.get(section + ":" + key);
    }

    /** 该原始节名是否是某个已存在父节的子层（[parent.N]）。 */
    public boolean rwxIsInheritanceLayer(String section) {
        if (section == null) {
            return false;
        }
        Map<String, RwxLayerInfo> memo = new HashMap<String, RwxLayerInfo>();
        RwxLayerInfo info = rwxLayerInfoOf(section, memo);
        return info != null && info.path.length > 0;
    }

    private static final class RwxLayerInfo {
        final String root;
        final int[] path;

        RwxLayerInfo(String root, int[] path) {
            this.root = root;
            this.path = path;
        }
    }

    private static boolean rwxIsDigits(String s) {
        if (s == null || s.length() == 0) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static String rwxLayerName(String base, int[] segs, int count) {
        if (count <= 0) {
            return base;
        }
        StringBuilder sb = new StringBuilder(base);
        for (int i = 0; i < count; i++) {
            sb.append('.').append(segs[i]);
        }
        return sb.toString();
    }

    /**
     * 计算原始节 name 的根节与层路径：把末尾的 {@code .数字} 段逐段剥掉，
     * 在剩下的前缀里找最近一个「原始节表里存在」的节作为祖先。
     * 找不到祖先（例如 {@code [canBuild_DR.yang Tank]} 这种名字里带点但后缀不是数字，
     * 或只有 {@code [foo.1]} 没有 {@code [foo]}）时按普通节处理（root=name，path 为空）。
     */
    private RwxLayerInfo rwxLayerInfoOf(String name, Map<String, RwxLayerInfo> memo) {
        RwxLayerInfo cached = memo.get(name);
        if (cached != null) {
            return cached;
        }
        String base = name;
        ArrayList<Integer> segsRev = new ArrayList<Integer>();
        while (true) {
            int dot = base.lastIndexOf('.');
            if (dot <= 0 || dot >= base.length() - 1) {
                break;
            }
            String suffix = base.substring(dot + 1);
            if (!rwxIsDigits(suffix)) {
                break;
            }
            int v;
            try {
                v = Integer.parseInt(suffix);
            } catch (NumberFormatException e) {
                break;
            }
            if (v < 0) {
                break;
            }
            segsRev.add(Integer.valueOf(v));
            base = base.substring(0, dot);
        }
        if (segsRev.isEmpty()) {
            RwxLayerInfo info = new RwxLayerInfo(name, new int[0]);
            memo.put(name, info);
            return info;
        }
        int n = segsRev.size();
        int[] segs = new int[n];
        for (int i = 0; i < n; i++) {
            segs[i] = segsRev.get(n - 1 - i).intValue();
        }
        for (int count = n - 1; count >= 0; count--) {
            String cand = rwxLayerName(base, segs, count);
            if (cand.equals(name) || !this.sections.containsKey(cand)) {
                continue;
            }
            RwxLayerInfo parent = rwxLayerInfoOf(cand, memo);
            int extra = n - count;
            int[] path = new int[parent.path.length + extra];
            System.arraycopy(parent.path, 0, path, 0, parent.path.length);
            for (int j = 0; j < extra; j++) {
                path[parent.path.length + j] = segs[count + j];
            }
            RwxLayerInfo info = new RwxLayerInfo(parent.root, path);
            memo.put(name, info);
            return info;
        }
        RwxLayerInfo info = new RwxLayerInfo(name, new int[0]);
        memo.put(name, info);
        return info;
    }

    private static int rwxCompareLayerPath(int[] a, int[] b) {
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            if (a[i] != b[i]) {
                return a[i] < b[i] ? -1 : 1;
            }
        }
        return Integer.compare(a.length, b.length);
    }

    private void rwxResolveInheritance() {
        this.rwxResolvedDirty = false;
        LinkedHashMap<String, LinkedHashMap<String, String>> resolved =
                new LinkedHashMap<String, LinkedHashMap<String, String>>();
        HashMap<String, String> origin = new HashMap<String, String>();
        Map<String, RwxLayerInfo> infoMap = new HashMap<String, RwxLayerInfo>();
        ArrayList<String> rootOrder = new ArrayList<String>();
        HashMap<String, ArrayList<String>> layersByRoot = new HashMap<String, ArrayList<String>>();
        for (String name : this.sections.keySet()) {
            RwxLayerInfo info = rwxLayerInfoOf(name, infoMap);
            if (info.path.length == 0) {
                rootOrder.add(name);
            } else {
                ArrayList<String> list = layersByRoot.get(info.root);
                if (list == null) {
                    list = new ArrayList<String>();
                    layersByRoot.put(info.root, list);
                }
                list.add(name);
            }
        }
        for (int ri = 0; ri < rootOrder.size(); ri++) {
            String root = rootOrder.get(ri);
            LinkedHashMap<String, String> eff = new LinkedHashMap<String, String>();
            LinkedHashMap<String, String> rootMap = this.sections.get(root);
            if (rootMap != null) {
                for (Map.Entry<String, String> e : rootMap.entrySet()) {
                    eff.put(e.getKey(), e.getValue());
                    origin.put(root + ":" + e.getKey(), root);
                }
            }
            ArrayList<String> layers = layersByRoot.get(root);
            if (layers != null && !layers.isEmpty()) {
                final Map<String, RwxLayerInfo> sortInfo = infoMap;
                Collections.sort(layers, new Comparator<String>() {
                    @Override
                    public int compare(String a, String b) {
                        RwxLayerInfo ia = sortInfo.get(a);
                        RwxLayerInfo ib = sortInfo.get(b);
                        if (ia == null || ib == null) {
                            return 0;
                        }
                        return rwxCompareLayerPath(ia.path, ib.path);
                    }
                });
                for (int li = 0; li < layers.size(); li++) {
                    String layerName = layers.get(li);
                    LinkedHashMap<String, String> lm = this.sections.get(layerName);
                    if (lm == null) {
                        continue;
                    }
                    for (Map.Entry<String, String> e : lm.entrySet()) {
                        eff.put(e.getKey(), e.getValue());
                        origin.put(root + ":" + e.getKey(), layerName);
                    }
                }
            }
            resolved.put(root, eff);
        }
        this.rwxResolvedSections = resolved;
        this.rwxResolvedOrigin = origin;
    }

    /** 写入目标原始节：生效节里的 key 若来自某个子层，就改在定义它的那一层（保持覆盖关系）。 */
    private void rwxSetValueInternal(String str, String str2, String str3) {
        rwxResolvedSections();
        String origin = this.rwxResolvedOrigin == null ? null : this.rwxResolvedOrigin.get(str + ":" + str2);
        String target = origin != null ? origin : str;
        LinkedHashMap linkedHashMap = (LinkedHashMap) this.sections.get(target);
        if (linkedHashMap == null) {
            linkedHashMap = new LinkedHashMap();
            this.sections.put(target, linkedHashMap);
        }
        linkedHashMap.put(str2, str3);
        if (origin != null) {
            // 节结构没变（只是改了已存在 key 的值），同步更新生效视图即可，避免整表重算
            LinkedHashMap<String, String> eff = this.rwxResolvedSections == null ? null : this.rwxResolvedSections.get(str);
            if (eff != null) {
                eff.put(str2, str3);
            }
        } else {
            this.rwxResolvedDirty = true;
        }
    }

    /* JADX INFO: renamed from: a */
    public void enableStrict() {
        this.strict = true;
        this.trackReads = false;
    }

    /* JADX INFO: renamed from: a */
    public void trackRead(String str, String str2) {
        trackReadWithSource(str, str2, "Unknown");
    }

    /* JADX INFO: renamed from: a */
    public void trackReadWithSource(String str, String str2, String str3) {
        if (this.trackReads) {
            this.usedKeys.add(str + ":" + str2);
        }
    }

    /* JADX INFO: renamed from: b */
    public void checkForUnusedKeys() {
        if (!this.trackReads) {
            throw new RuntimeException("Not tracking reads");
        }
        LinkedHashMap<String, LinkedHashMap<String, String>> rwxEff = rwxResolvedSections();
        for (String str : rwxEff.keySet()) {
            if (str == null || !str.startsWith("template_")) {
                boolean z = false;
                String str2 = null;
                Map<String, String> map = rwxEff.get(str);
                for (String str3 : map.keySet()) {
                    if (str3 == null || (!str3.startsWith("@define ") && !str3.startsWith("@global "))) {
                        if (!this.usedKeys.contains(str + ":" + str3)) {
                            if (!"IGNORE".equals((String) map.get(str3)) && str2 == null) {
                                if (str3 != null && str3.trim().equals(VariableScope.nullOrMissingString)) {
                                    str2 = this.fileName + " Found line in [" + str + "] with no key name.";
                                } else {
                                    str2 = this.fileName + ": The key '[" + str + "]" + str3 + "' was not used. (hint: make sure it's valid and in the right section)";
                                }
                            }
                        } else {
                            z = true;
                        }
                    }
                }
                if (str2 != null) {
                    if (z || rwxEff.size() == 1) {
                        throw new RuntimeException(str2);
                    }
                    throw new RuntimeException(this.fileName + ": No keys in section: [" + str + "] were used (is this section named correctly?)");
                }
            }
        }
    }

    /* JADX INFO: renamed from: c */
    public int getHash() {
        try {
            MessageDigest messageDigest = MessageDigest.getInstance("MD5");
            LinkedHashMap<String, LinkedHashMap<String, String>> rwxEff = rwxResolvedSections();
            for (String str : rwxEff.keySet()) {
                Map<String, String> map = rwxEff.get(str);
                for (String str2 : map.keySet()) {
                    messageDigest.update((str + ":" + str2 + ":" + ((String) map.get(str2))).getBytes("UTF-8"));
                }
            }
            return new BigInteger(1, messageDigest.digest()).intValue();
        } catch (UnsupportedEncodingException e) {
            throw new RuntimeException(e);
        } catch (NoSuchAlgorithmException e2) {
            throw new RuntimeException(e2);
        }
    }

    public IniFile(String str) throws IOException {
        this.fileName = "ini";
        this.fileName = str;
        this.path = str;
        loadFile(str);
    }

    public IniFile(InputStream inputStream, String str) throws IOException {
        this.fileName = "ini";
        this.fileName = str;
        loadStream(inputStream);
    }

    /* JADX INFO: renamed from: a */
    public void loadFile(String str) throws IOException {
        parse(new BufferedReader(new FileReader(str)));
    }

    /* JADX INFO: renamed from: a */
    public void loadStream(InputStream inputStream) throws IOException {
        parse(new BufferedReader(new InputStreamReader(inputStream, "UTF-8")));
    }

    /* JADX INFO: renamed from: a */

    public void parse(BufferedReader bufferedReader) throws IOException {
        try {
            int var2 = 0;
            String var4 = null;
            boolean var5 = false;
            String var6 = "\"\"\"";
            String var7 = "";
            boolean var8 = false;

            String var3;
            label168:
            while ((var3 = bufferedReader.readLine()) != null) {
                var2++;
                if (var3.startsWith("\ufeff")) {
                    var3 = var3.substring(1);
                }

                String var9 = var3.trim();
                boolean var10 = false;
                if (var5 || !var9.startsWith("#")) {
                    if (Utility.containsSubstring(var3, "\"\"\"")) {
                        int var11 = 0;
                        if (!var5 && var3.trim().startsWith("\"\"\"")) {
                            var8 = true;
                        }

                        while (true) {
                            int var12 = var3.indexOf("\"\"\"", var11);
                            if (var12 == -1) {
                                var7 = var7 + var3.substring(var11, var3.length());
                                if (var5) {
                                    continue label168;
                                }

                                if (var8) {
                                    var7 = "";
                                    var8 = false;
                                    continue label168;
                                }

                                var3 = var7;
                                var7 = "";
                                var8 = false;
                                var10 = true;
                                break;
                            }

                            var7 = var7 + var3.substring(var11, var12);
                            var11 = var12 + 3;
                            var5 = !var5;
                        }
                    } else if (var5) {
                        var7 = var7 + var3;
                        continue;
                    }

                    if (var9.length() != 0) {
                        if (Utility.containsSubstring(var3, "[")) {
                            Matcher var19 = sectionPattern.matcher(var3);
                            if (var19.matches()) {
                                var4 = var19.group(1).trim();
                                continue;
                            }
                        }

                        if (var4 == null || !var4.startsWith("comment_")) {
                            Matcher var20 = keyValuePattern.matcher(var3);
                            if (var20.matches()) {
                                if (var4 == null) {
                                    GameEngine.logColored("IniFile: " + this.fileName + "  line " + var2 + " is not in a [section]:'" + var3 + "'");
                                    this.errors.add("Line " + var2 + " is not in a [section]: '" + var3 + "'");
                                } else {
                                    String var22 = var20.group(1).trim();
                                    String var13 = var20.group(2);
                                    if (!var10) {
                                        var13 = var13.trim();
                                    }

                                    if (var22.equals("")) {
                                        String var25 = this.fileName + ": Unexpected format on line " + var2 + ": Key cannot be empty for line '" + var3 + "'";
                                        throw new IOException(var25);
                                    }

                                    LinkedHashMap var14 = this.sections.get(var4);
                                    if (var14 == null) {
                                        this.sections.put(var4, var14 = new LinkedHashMap());
                                    }

                                    if (var14.get(var22) != null) {
                                        this.duplicateKeys.add(new ConfigKeyValue(var4, var22));
                                    }

                                    var14.put(var22, var13);
                                }
                            } else {
                                var20 = controlCharPattern.matcher(var3);
                                if (var20.find()) {
                                    if (var3.length() != 1) {
                                        String var23 = var3.replaceAll("\\p{C}", "?");
                                        String var24 = this.fileName + ": Unexpected format on line:" + var2 + ": '" + var23 + "' in ini file (hint: This line might have hidden unicode)";
                                        throw new IOException(var24);
                                    }
                                } else {
                                    GameEngine.logColored(this.fileName + ": Unexpected format on line:" + var2 + ": '" + var3 + "' in ini file");
                                    this.errors.add(var3);
                                }
                            }
                        }
                    }
                }
            }

            if (var5) {
                String var18 = this.fileName + ": End of file while in multi-line string (hint: You are likely missing a closing \"\"\")";
                throw new IOException(var18);
            }
        } finally {
            bufferedReader.close();
            this.rwxResolvedDirty = true;
        }
    }

    /* JADX INFO: renamed from: a */
    private String getValueInternal(String str, String str2, boolean z, String str3) {
        String valueOrThrow = getValueOrThrow(str, str2, z);
        if (valueOrThrow != null) {
            trackReadWithSource(str, str2, str3);
        }
        return valueOrThrow;
    }

    /* JADX INFO: renamed from: b */
    public String getValue(String str, String str2) {
        Map map = (Map) rwxResolvedSections().get(str);
        if (map == null) {
            return null;
        }
        return (String) map.get(str2);
    }

    /* JADX INFO: renamed from: a */
    private String getValueOrThrow(String str, String str2, boolean z) {
        Map map = (Map) rwxResolvedSections().get(str);
        if (map == null) {
            if (!z) {
                throw new RuntimeException("Could not find section: [" + str + "] in configuration file");
            }
            return null;
        }
        String str3 = (String) map.get(str2);
        if (str3 == null) {
            if (!z) {
                throw new RuntimeException("Could not find: " + str2 + " in configuration file under [" + str + "]");
            }
            return null;
        }
        if (str3.equals("IGNORE")) {
            if (!z) {
                throw new RuntimeException("Key: " + str2 + " under [" + str + "], is set to IGNORE but is required and has no default");
            }
            return null;
        }
        return str3;
    }

    /* JADX INFO: renamed from: a */
    public String getValueFromTwoKeys(String str, String str2, String str3, String str4) {
        String string = getString(str, str2, (String) null);
        String string2 = getString(str, str3, (String) null);
        if (string == null || string2 == null) {
            return string != null ? string : string2 != null ? string2 : str4;
        }
        throw new RuntimeException("[" + str + "]Cannot set " + str2 + " and " + str3 + " at the same time");
    }

    /* JADX INFO: renamed from: a */
    public Boolean getBooleanFromTwoKeys(String str, String str2, String str3, Boolean bool) {
        String valueFromTwoKeys = getValueFromTwoKeys(str, str2, str3, (String) null);
        if (valueFromTwoKeys == null) {
            return bool;
        }
        if (valueFromTwoKeys.equalsIgnoreCase("true")) {
            return true;
        }
        if (valueFromTwoKeys.equalsIgnoreCase("false")) {
            return false;
        }
        if (valueFromTwoKeys.equalsIgnoreCase("1")) {
            return true;
        }
        if (valueFromTwoKeys.equalsIgnoreCase("0")) {
            return false;
        }
        throw new RuntimeException(str2 + ": unexpected boolean value:'" + valueFromTwoKeys + "' in section:" + str);
    }

    /* JADX INFO: renamed from: a */
    public Boolean getBoolean(String str, String str2, Boolean bool) {
        String string = getString(str, str2, (String) null);
        if (string == null) {
            return bool;
        }
        if (string.equalsIgnoreCase("true")) {
            return true;
        }
        if (string.equalsIgnoreCase("false")) {
            return false;
        }
        if (string.equalsIgnoreCase("1")) {
            return true;
        }
        if (string.equalsIgnoreCase("0")) {
            return false;
        }
        throw new RuntimeException(str2 + ": unexpected boolean value:'" + string + "' in section:" + str);
    }

    /* JADX INFO: renamed from: c */
    public void throwFailedToFind(String str, String str2) {
        throw new RuntimeException("Could not find " + str2 + " in configuration file in section:" + str);
    }

    /* JADX INFO: renamed from: d */
    public boolean getBooleanStrict(String str, String str2) {
        Boolean bool = getBoolean(str, str2, (Boolean) null);
        if (bool == null) {
            throwFailedToFind(str, str2);
        }
        return bool.booleanValue();
    }

    /* JADX INFO: renamed from: e */
    public String getValueStrict(String str, String str2) {
        String string = getString(str, str2, (String) null);
        if (string == null) {
            throwFailedToFind(str, str2);
        }
        return string;
    }

    /* JADX INFO: renamed from: b */
    public String getString(String str, String str2, String str3) {
        String valueInternal = getValueInternal(str, str2, true, "string");
        if (valueInternal == null) {
            return str3;
        }
        if (valueInternal.contains("%{") && valueInternal.contains("}")) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Doesn't support dynamic %{} sections");
        }
        return valueInternal;
    }

    /* JADX INFO: renamed from: c */
    public String getStringRaw(String str, String str2, String str3) {
        String valueInternal = getValueInternal(str, str2, true, "string");
        if (valueInternal == null) {
            return str3;
        }
        return valueInternal;
    }

    /* JADX INFO: renamed from: f */
    public String getStringRawStrict(String str, String str2) {
        String stringRaw = getStringRaw(str, str2, (String) null);
        if (stringRaw == null) {
            throwFailedToFind(str, str2);
        }
        return stringRaw;
    }

    /* JADX INFO: renamed from: b */
    public static String unescape(String str) {
        if (str == null) {
            return null;
        }
        return Utility.replaceSubstring(str, "\\n", "\n");
    }

    /* JADX INFO: renamed from: a */
    public LocalizedText getUnitReference(CustomUnitConfig customUnitConfig, String str, String str2, String str3) throws ConfigParseException {
        LocaleString localeString = getLocaleString(str, str2, str3, true);
        if (localeString == null) {
            return null;
        }
        try {
            return new LocalizedText(customUnitConfig, localeString);
        } catch (RuntimeException e) {
            e.printStackTrace();
            throw new ConfigParseException("[" + str + "]" + str2 + ": " + e.getMessage());
        }
    }

    /* JADX INFO: renamed from: a */
    public LocaleString getLocaleString(String str, String str2, String str3, boolean z) {
        String string;
        String valueStrict;
        if (z) {
            string = getStringRaw(str, str2, (String) null);
        } else {
            string = getString(str, str2, (String) null);
        }
        if (string == null) {
            if (str3 == null) {
                return null;
            }
            string = str3;
        }
        String strUnescape = unescape(string);
        LocaleString localeString = new LocaleString();
        if (strUnescape != null && strUnescape.startsWith("i:")) {
            localeString.text = strUnescape.substring("i:".length());
            localeString.text = localeString.text.trim();
            Locale.get(localeString.text, new Object[0]);
            return localeString;
        }
        ArrayList arrayList = new ArrayList();
        LanguagePart languagePart = new LanguagePart();
        languagePart.locale = null;
        languagePart.text = strUnescape;
        arrayList.add(languagePart);
        String str4 = str2 + "_";
        for (String str5 : getKeysStartingWith(str, str4)) {
            String lowerCase = str5.substring(str4.length()).toLowerCase(java.util.Locale.ROOT);
            if (z) {
                valueStrict = getStringRawStrict(str, str5);
            } else {
                valueStrict = getValueStrict(str, str5);
            }
            String strUnescape2 = unescape(valueStrict);
            LanguagePart languagePart2 = new LanguagePart();
            languagePart2.locale = lowerCase;
            languagePart2.text = strUnescape2;
            arrayList.add(languagePart2);
        }
        localeString.localizedItems = (LanguagePart[]) arrayList.toArray(new LanguagePart[0]);
        localeString.resolveText();
        return localeString;
    }

    /* JADX INFO: renamed from: a */
    public LogicBoolean getLogicBoolean(CustomUnitConfig customUnitConfig, String str, String str2) {
        try {
            return LogicBoolean.create(customUnitConfig, getValueStrict(str, str2), null);
        } catch (RuntimeException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": " + e.getMessage(), e);
        }
    }

    /* JADX INFO: renamed from: a */
    public LogicBoolean getLogicBoolean(CustomUnitConfig customUnitConfig, String str, String str2, LogicBoolean logicBoolean) {
        try {
            return LogicBoolean.create(customUnitConfig, getString(str, str2, (String) null), logicBoolean);
        } catch (RuntimeException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": " + e.getMessage(), e);
        }
    }

    /* JADX INFO: renamed from: b */
    public LogicBoolean getInt(CustomUnitConfig customUnitConfig, String str, String str2, LogicBoolean logicBoolean) {
        return getLogicBooleanWithReturnType(customUnitConfig, str, str2, logicBoolean, LogicBoolean.ReturnType.unit);
    }

    /* JADX INFO: renamed from: c */
    public LogicBoolean getLogicBooleanNumber(CustomUnitConfig customUnitConfig, String str, String str2, LogicBoolean logicBoolean) {
        return getLogicBooleanWithReturnType(customUnitConfig, str, str2, logicBoolean, LogicBoolean.ReturnType.number);
    }

    /* JADX INFO: renamed from: a */
    public LogicBoolean getLogicBooleanWithReturnType(CustomUnitConfig customUnitConfig, String str, String str2, LogicBoolean logicBoolean, LogicBoolean.ReturnType returnType) {
        return getLogicBooleanBlockWithReturnType(getString(str, str2, (String) null), customUnitConfig, str, str2, logicBoolean, returnType);
    }

    /* JADX INFO: renamed from: a */
    public static LogicBoolean getLogicBooleanBlock(String str, CustomUnitConfig customUnitConfig, String str2, String str3, LogicBoolean logicBoolean) {
        return getLogicBooleanBlockWithReturnType(str, customUnitConfig, str2, str3, logicBoolean, LogicBoolean.ReturnType.unit);
    }

    /* JADX INFO: renamed from: a */
    public static LogicBoolean getLogicBooleanBlockWithReturnType(String str, CustomUnitConfig customUnitConfig, String str2, String str3, LogicBoolean logicBoolean, LogicBoolean.ReturnType returnType) {
        if (str == null) {
            return logicBoolean;
        }
        try {
            if (returnType == LogicBoolean.ReturnType.number && Utility.isNumeric(str)) {
                return LogicBoolean.StaticValueBoolean.getStaticNumber(str);
            }
            if (str.toLowerCase(java.util.Locale.ROOT).startsWith("unitref ")) {
                str = str.substring("unitref ".length()).trim();
            }
            LogicBoolean booleanBlock = LogicBooleanLoader.parseBooleanBlock(customUnitConfig, str, false);
            if (booleanBlock == null) {
                return null;
            }
            LogicBoolean.ReturnType returnType2 = booleanBlock.getReturnType();
            if (returnType2 != returnType) {
                throw new RuntimeException("[" + str2 + "]" + str3 + ": Type mismatch. Expected type:" + returnType + " got:" + returnType2);
            }
            return booleanBlock;
        } catch (RuntimeException e) {
            throw new RuntimeException("[" + str2 + "]" + str3 + ": " + e.getMessage(), e);
        }
    }

    /* JADX INFO: renamed from: a */
    public AnimationTag getAnimationTag(String str, String str2, AnimationTag animationTag) throws ConfigParseException {
        String string = getString(str, str2, (String) null);
        if (string == null) {
            return animationTag;
        }
        if (string.trim().equals(VariableScope.nullOrMissingString)) {
            return animationTag;
        }
        if (string.contains(",")) {
            throw new ConfigParseException("[" + str + "]" + str2 + ": Expected single tag, got:" + string);
        }
        return AnimationTag.c(string);
    }

    /* JADX INFO: renamed from: a */
    public AnimationSet getAnimationSet(CustomUnitConfig customUnitConfig, String str, String str2, AnimationSet animationSet) {
        return AnimationTag.a(getString(str, str2, (String) null), animationSet);
    }

    /* JADX INFO: renamed from: a */
    public CustomUnitActionHandler getCustomUnitAction(CustomUnitConfig customUnitConfig, String str, String str2, CustomUnitActionHandler customUnitActionHandler) {
        String string = getString(str, str2, (String) null);
        if (string == null) {
            return customUnitActionHandler;
        }
        return customUnitConfig.addActionHandler(string, str2, str);
    }

    /* JADX INFO: renamed from: a */
    public Resource getAttachmentData(CustomUnitConfig customUnitConfig, String str, String str2, Resource resource, boolean z) {
        Resource resourceA;
        String string = getString(str, str2, (String) null);
        if (string == null) {
            return resource;
        }
        if (z && (resourceA = Resource.a(string)) != null) {
            return resourceA;
        }
        Resource resourceFindCustomResourceInList = customUnitConfig.findCustomResourceInList(string);
        if (resourceFindCustomResourceInList == null) {
            throw new BooleanParseException("[" + str + "]" + str2 + ": Could not find custom resource type of:" + string);
        }
        return resourceFindCustomResourceInList;
    }

    /* JADX INFO: renamed from: a */
    public Integer getColorAsInt(String str, String str2, Integer num) {
        String string = getString(str, str2, (String) null);
        if (string == null) {
            return num;
        }
        if (string.equals(VariableScope.nullOrMissingString)) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Unknown color: ''");
        }
        try {
            return Integer.valueOf(ArgbColor.a(string));
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Unknown color:" + string);
        }
    }

    /* JADX INFO: renamed from: g */
    public int getIntStrict(String str, String str2) {
        String valueInternal = getValueInternal(str, str2, false, "int");
        try {
            return Integer.parseInt(valueInternal);
        } catch (NumberFormatException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Not a static integer: " + valueInternal);
        }
    }

    /* JADX INFO: renamed from: a */
    public Short getShort(String str, String str2, Short sh) {
        String valueInternal = getValueInternal(str, str2, true, "short");
        if (valueInternal == null) {
            return sh;
        }
        try {
            return Short.valueOf(Short.parseShort(valueInternal));
        } catch (NumberFormatException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Not a static integer: " + valueInternal);
        }
    }

    /* JADX INFO: renamed from: b */
    public Integer getInt(String str, String str2, Integer num) {
        String valueInternal = getValueInternal(str, str2, true, "int");
        if (valueInternal == null) {
            return num;
        }
        try {
            return Integer.valueOf(Integer.parseInt(valueInternal));
        } catch (NumberFormatException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Not a static integer: " + valueInternal);
        }
    }

    /* JADX INFO: renamed from: a */
    public Float getFloat(String str, String str2, Float f) {
        String valueInternal = getValueInternal(str, str2, true, "float");
        if (valueInternal == null) {
            return f;
        }
        try {
            return Float.valueOf(Float.parseFloat(valueInternal));
        } catch (NumberFormatException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Not a static float: " + valueInternal);
        }
    }

    /* JADX INFO: renamed from: a */
    public PointF getPointF(String str, String str2, PointF pointF) {
        String valueInternal = getValueInternal(str, str2, true, "point");
        if (valueInternal == null) {
            return pointF;
        }
        if (valueInternal.equalsIgnoreCase("NONE")) {
            return null;
        }
        try {
            String[] strArrSplit = valueInternal.split(",");
            if (strArrSplit.length != 2) {
                throw new NumberFormatException("Got:" + strArrSplit.length + " elements expected 2");
            }
            PointF pointF2 = new PointF();
            pointF2.x = Float.parseFloat(strArrSplit[0]);
            pointF2.y = Float.parseFloat(strArrSplit[1]);
            return pointF2;
        } catch (NumberFormatException e) {
            throw new RuntimeException("Failed to read point:" + valueInternal + " in key:" + str2 + " section:" + str + " expected format: x,y");
        }
    }

    /* JADX INFO: renamed from: a */
    public Vector3D getVector3D(String str, String str2, Vector3D vector3D) {
        String valueInternal = getValueInternal(str, str2, true, "point3d");
        if (valueInternal == null) {
            return vector3D;
        }
        if (valueInternal.equalsIgnoreCase("NONE")) {
            return null;
        }
        try {
            String[] strArrSplit = valueInternal.split(",");
            if (strArrSplit.length != 2 && strArrSplit.length != 3) {
                throw new NumberFormatException("Got:" + strArrSplit.length + " elements expected 2 or 3");
            }
            Vector3D vector3D2 = new Vector3D();
            vector3D2.x = Float.parseFloat(strArrSplit[0]);
            vector3D2.y = Float.parseFloat(strArrSplit[1]);
            if (strArrSplit.length > 2) {
                vector3D2.z = Float.parseFloat(strArrSplit[2]);
            }
            return vector3D2;
        } catch (NumberFormatException e) {
            throw new RuntimeException("Failed to read point:" + valueInternal + " in key:" + str2 + " section:" + str + " expected format: x,y,[height]");
        }
    }

    /* JADX INFO: renamed from: h */
    public Float getFloatStrict(String str, String str2) {
        Float time = getTime(str, str2, (Float) null);
        if (time == null) {
            throw new RuntimeException("Could not find key:" + str2 + " in section:" + str);
        }
        return time;
    }

    /* JADX INFO: renamed from: b */
    public Float getTime(String str, String str2, Float f) {
        return getFloatOrTime(str, str2, f, false);
    }

    /* JADX INFO: renamed from: c */
    public Float getTimeAsFrames(String str, String str2, Float f) {
        Float floatOrTime = getFloatOrTime(str, str2, (Float) null, false);
        if (floatOrTime == null) {
            return f;
        }
        return Float.valueOf(floatOrTime.floatValue() * 16.666666f);
    }

    /* JADX INFO: renamed from: a */
    public Float getFloatOrTime(String str, String str2, Float f, boolean z) {
        String valueInternal = getValueInternal(str, str2, true, "time");
        if (valueInternal == null) {
            return f;
        }
        try {
            return Float.valueOf(parseUnitValue(valueInternal, z, str, str2));
        } catch (NumberFormatException e) {
            throw new RuntimeException("Failed to read time:" + valueInternal + " in key:" + str2 + " section:" + str + " expected a float with optional 's' or 'ms' postfix");
        }
    }

    /* JADX INFO: renamed from: d */
    public Float getInvertedTime(String str, String str2, Float f) {
        return getFloatOrTime(str, str2, f, true);
    }

    /* JADX INFO: renamed from: a */
    public static float parseUnitValue(String str, boolean z, String str2, String str3) {
        float f;
        boolean z2 = false;
        if (str.endsWith("s")) {
            str = str.substring(0, str.length() - 1);
            f = 60.0f;
            z2 = true;
        } else {
            f = 1.0f;
        }
        try {
            float f2 = Float.parseFloat(str) * f;
            if (z) {
                if (z2) {
                    return 1.0f / f2;
                }
                return f2;
            }
            return f2;
        } catch (NumberFormatException e) {
            throw new RuntimeException("[" + str2 + "]" + str3 + ": Failed to read time:" + str + " expected a float with optional 's' postfix");
        }
    }

    /* JADX INFO: renamed from: i */
    public float getFloatStrictRaw(String str, String str2) {
        String valueInternal = getValueInternal(str, str2, false, "float");
        try {
            return Float.parseFloat(valueInternal);
        } catch (NumberFormatException e) {
            throw new RuntimeException("Failed to read float:" + valueInternal + " in key:" + str2 + " section:" + str);
        }
    }

    /* JADX INFO: renamed from: j */
    public double getDoubleStrictRaw(String str, String str2) {
        String valueInternal = getValueInternal(str, str2, false, "double");
        try {
            return Double.parseDouble(valueInternal);
        } catch (NumberFormatException e) {
            throw new RuntimeException("Failed to read float:" + valueInternal + " in key:" + str2 + " section:" + str);
        }
    }

    /* JADX INFO: renamed from: a */
    public double getDouble(String str, String str2, double d) {
        String valueInternal = getValueInternal(str, str2, true, "double");
        if (valueInternal == null) {
            return d;
        }
        try {
            return Double.parseDouble(valueInternal);
        } catch (NumberFormatException e) {
            throw new RuntimeException("Failed to read float:" + valueInternal + " in key:" + str2 + " section:" + str);
        }
    }

    /* JADX INFO: renamed from: a */
    public long getLong(String str, String str2, long j) {
        String valueInternal = getValueInternal(str, str2, true, "long");
        if (valueInternal == null) {
            return j;
        }
        try {
            return Long.parseLong(valueInternal);
        } catch (NumberFormatException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Failed to read long:" + valueInternal + " in key:" + str2 + " section:" + str);
        }
    }

    /* JADX INFO: renamed from: d */
    public void setValueIfMissing(String str, String str2, String str3) {
        if (this.strict) {
            throw new RuntimeException("locked changes");
        }
        Map<String, String> eff = rwxResolvedSections().get(str);
        if (eff != null && eff.get(str2) != null) {
            return;
        }
        rwxSetValueInternal(str, str2, str3);
    }

    /* JADX INFO: renamed from: e */
    public void setValue(String str, String str2, String str3) {
        if (this.strict) {
            throw new RuntimeException("locked changes");
        }
        rwxSetValueInternal(str, str2, str3);
    }

    /* JADX INFO: renamed from: a */
    public void merge(IniFile iniFile) {
        if (this.strict) {
            throw new RuntimeException("locked changes");
        }
        // RWX：源文件按「生效视图」（已叠加其自身子层）扁平合并进本文件的根节：
        // 源文件的子层（[core.1]）不写入本文件，避免父文件子层反过来盖住本文件自己的根节；
        // 本文件已有的 key 优先，源文件只补缺。本文件自己的子层在本文件求值时再叠加。
        LinkedHashMap<String, LinkedHashMap<String, String>> srcEff = iniFile.rwxResolvedSections();
        for (String str : srcEff.keySet()) {
            LinkedHashMap<String, String> linkedHashMap = srcEff.get(str);
            if (!getBoolean(str, "@copyFrom_skipThisSection", (Boolean) false).booleanValue()) {
                LinkedHashMap linkedHashMap2 = (LinkedHashMap) this.sections.get(str);
                if (linkedHashMap2 == null) {
                    linkedHashMap2 = new LinkedHashMap();
                    this.sections.put(str, linkedHashMap2);
                }
                for (String str2 : linkedHashMap.keySet()) {
                    if (linkedHashMap2.get(str2) == null) {
                        linkedHashMap2.put(str2, linkedHashMap.get(str2));
                    }
                }
            }
        }
        this.rwxResolvedDirty = true;
    }

    /* JADX INFO: renamed from: a */
    public Rect getRect(String str, String str2, Rect rect) {
        String string = getString(str, str2, (String) null);
        if (string == null) {
            return rect;
        }
        String[] strArrSplit = string.split(",");
        if (strArrSplit.length != 4) {
            throw new RuntimeException("[" + str + "]" + str2 + ": getRect: expected 4 ints, not:" + strArrSplit.length);
        }
        try {
            return new Rect(Integer.valueOf(strArrSplit[0].trim()).intValue(), Integer.valueOf(strArrSplit[1].trim()).intValue(), Integer.valueOf(strArrSplit[2].trim()).intValue(), Integer.valueOf(strArrSplit[3].trim()).intValue());
        } catch (NumberFormatException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": getRect expected ints got: " + string);
        }
    }

    /* JADX INFO: renamed from: a */
    public Enum getEnum(String str, String str2, Enum r8, Class cls) {
        try {
            return parseEnum(getString(str, str2, (String) null), r8, cls);
        } catch (ConfigParseException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": " + e.getMessage(), e);
        }
    }

    /* JADX INFO: renamed from: a */
    public static Enum parseEnum(String str, Enum r4, Class cls) throws ConfigParseException {
        if (str == null) {
            return r4;
        }
        String strTrim = str.trim();
        for (Object obj : cls.getEnumConstants()) {
            Enum r0 = (Enum) obj;
            if (r0.name().equalsIgnoreCase(strTrim)) {
                return r0;
            }
        }
        throw createEnumParseException(strTrim, cls);
    }

    /* JADX INFO: renamed from: a */
    private static RuntimeException createEnumParseException(String str, Class cls) throws ConfigParseException {
        String str2 = VariableScope.nullOrMissingString;
        for (Object obj : cls.getEnumConstants()) {
            Enum r0 = (Enum) obj;
            if (!str2.equals(VariableScope.nullOrMissingString)) {
                str2 = str2 + ",";
            }
            str2 = str2 + r0.name();
        }
        throw new ConfigParseException("Unknown value: " + str + " (Expected: " + Utility.truncateWithEllipsis(str2, 100) + ")");
    }

    /* JADX INFO: renamed from: c */
    public FastArrayList<String> getSectionsWithKey(String str) {
        FastArrayList fastArrayList = new FastArrayList();
        LinkedHashMap<String, LinkedHashMap<String, String>> rwxEff = rwxResolvedSections();
        for (String str2 : rwxEff.keySet()) {
            if (((Map) rwxEff.get(str2)).get(str) != null) {
                fastArrayList.add(str2);
            }
        }
        return fastArrayList;
    }

    /* JADX INFO: renamed from: d */
    public FastArrayList<String> getSectionsWithKeyStartingWith(String str) {
        FastArrayList fastArrayList = new FastArrayList();
        LinkedHashMap<String, LinkedHashMap<String, String>> rwxEff = rwxResolvedSections();
        for (String str2 : rwxEff.keySet()) {
            Map map = (Map) rwxEff.get(str2);
            Iterator it = map.keySet().iterator();
            while (true) {
                if (it.hasNext()) {
                    String str3 = (String) it.next();
                    if (str3.startsWith(str) && !"IGNORE".equals(map.get(str3))) {
                        fastArrayList.add(str2);
                        break;
                    }
                } else {
                    break;
                }
            }
        }
        return fastArrayList;
    }

    /* JADX INFO: renamed from: d */
    public LinkedHashMap getSectionsMap() {
        // RWX：返回生效视图（子层已折叠进逻辑节）。调用方只读遍历；写请走 setValue/setValueIfMissing。
        return rwxResolvedSections();
    }

    /* JADX INFO: renamed from: k */
    public FastArrayList<String> getKeysStartingWith(String str, String str2) {
        FastArrayList fastArrayList = new FastArrayList();
        Map<String, String> map = rwxResolvedSections().get(str);
        if (map != null) {
            for (String str3 : map.keySet()) {
                if (str3.startsWith(str2) && !"IGNORE".equals(map.get(str3))) {
                    fastArrayList.add(str3);
                }
            }
        }
        return fastArrayList;
    }

    /* JADX INFO: renamed from: f */
    public FastArrayList getKeysStartingWithTwoPrefixes(String str, String str2, String str3) {
        FastArrayList fastArrayList = new FastArrayList();
        Map<String, String> map = (Map) rwxResolvedSections().get(str);
        if (map != null) {
            for (String str4 : map.keySet()) {
                if (str4.startsWith(str2) || str4.startsWith(str3)) {
                    fastArrayList.add(str4);
                }
            }
        }
        return fastArrayList;
    }

    /* JADX INFO: renamed from: l */
    public boolean hasKeyStartingWith(String str, String str2) {
        Map map = (Map) rwxResolvedSections().get(str);
        if (map != null) {
            Iterator it = map.keySet().iterator();
            while (it.hasNext()) {
                if (((String) it.next()).startsWith(str2)) {
                    return true;
                }
            }
            return false;
        }
        return false;
    }

    /* JADX INFO: renamed from: e */
    public FastArrayList<String> getSectionsStartingWith(String str) {
        FastArrayList fastArrayList = new FastArrayList();
        for (String str2 : rwxResolvedSections().keySet()) {
            if (str2.startsWith(str) && isSectionNotEmpty(str2)) {
                fastArrayList.add(str2);
            }
        }
        return fastArrayList;
    }

    /* JADX INFO: renamed from: m */
    public FastArrayList<String> getSectionsStartingWithOr(String str, String str2) {
        FastArrayList fastArrayList = new FastArrayList();
        for (String str3 : rwxResolvedSections().keySet()) {
            if (str3.startsWith(str) || str3.startsWith(str2)) {
                if (isSectionNotEmpty(str3)) {
                    fastArrayList.add(str3);
                }
            }
        }
        return fastArrayList;
    }

    /* JADX INFO: renamed from: f */
    public boolean hasSection(String str) {
        if (rwxResolvedSections().get(str) != null) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: g */
    public boolean isSectionNotEmpty(String str) {
        Map<String, String> map = rwxResolvedSections().get(str);
        if (map == null) {
            return false;
        }
        for (String str2 : map.keySet()) {
            if (str2 != null && !str2.startsWith("@")) {
                return true;
            }
        }
        return false;
    }

    /* JADX INFO: renamed from: n */
    public boolean hasKey(String str, String str2) {
        if (getValueOrThrow(str, str2, true) != null) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: g */
    public static boolean parseBoolean(String str, String str2, String str3) {
        if (str3.equalsIgnoreCase("true")) {
            return true;
        }
        if (str3.equalsIgnoreCase("false")) {
            return false;
        }
        throw new RuntimeException("[" + str + "]" + str2 + ": Unexpected boolean value:'" + str3 + "'");
    }

    /* JADX INFO: renamed from: h */
    public static float parseFloat(String str, String str2, String str3) {
        try {
            return Float.parseFloat(str3);
        } catch (NumberFormatException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Failed to read float:" + str3);
        }
    }

    /* JADX INFO: renamed from: i */
    public static int parseInt(String str, String str2, String str3) {
        try {
            return Integer.parseInt(str3);
        } catch (NumberFormatException e) {
            throw new RuntimeException("[" + str + "]" + str2 + ": Failed to read int:" + str3);
        }
    }

    /* JADX INFO: renamed from: j */
    public static AnimationTag parseAnimationTag(String str, String str2, String str3) throws ConfigParseException {
        String strTrim = str3.trim();
        if (strTrim.contains(",")) {
            throw new ConfigParseException("[" + str + "]" + str2 + ": Unexpected single tag, got:'" + strTrim + "'");
        }
        if (strTrim.contains("\"")) {
            throw new ConfigParseException("[" + str + "]" + str2 + ": tag cannot contain quote, got:'" + strTrim + "'");
        }
        if (strTrim.contains("'")) {
            throw new ConfigParseException("[" + str + "]" + str2 + ": tag cannot contain quote, got:'" + strTrim + "'");
        }
        if (strTrim.contains(" ")) {
            throw new ConfigParseException("[" + str + "]" + str2 + ": tag cannot contain space, got:'" + strTrim + "'");
        }
        return AnimationTag.c(strTrim);
    }
}
