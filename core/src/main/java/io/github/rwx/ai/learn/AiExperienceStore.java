package io.github.rwx.ai.learn;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 对局经验库的磁盘存储。
 *
 * <p>一个文件、一行一局、追加写。刻意做成"只追加 + 超限时整体重写"，
 * 因为对局结束才写一次，频率极低，不需要更复杂的东西。
 *
 * <p>所有 IO 失败都吞掉：经验库是锦上添花，绝不能让存档目录只读、
 * 磁盘满、杀毒软件锁文件这类事情把游戏搞崩。
 */
public final class AiExperienceStore {

    /** 库容量上限。超了就重写成最近的这么多条。 */
    public static final int MAX_RECORDS = 400;

    private final File file;
    private final Object lock = new Object();

    public AiExperienceStore(File file) {
        this.file = file;
    }

    public File file() {
        return this.file;
    }

    /**
     * 追加一条。返回是否真的落盘。
     * 超过 {@link #MAX_RECORDS} 时会顺带压缩，把最老的记录丢掉。
     */
    public boolean append(AiExperienceRecord record) {
        if (record == null || !record.isUsable()) {
            return false;
        }
        synchronized (this.lock) {
            try {
                ensureParent();
                boolean needCompact = countLines() >= MAX_RECORDS;
                if (needCompact) {
                    List<AiExperienceRecord> all = loadAllLocked();
                    all.add(record);
                    int from = Math.max(0, all.size() - MAX_RECORDS);
                    rewrite(all.subList(from, all.size()));
                } else {
                    appendLine(record.toLine());
                }
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    public List<AiExperienceRecord> loadAll() {
        synchronized (this.lock) {
            return loadAllLocked();
        }
    }

    /** 库里的记录条数（用于诊断行）。 */
    public int size() {
        return loadAll().size();
    }

    public boolean clear() {
        synchronized (this.lock) {
            try {
                if (this.file.exists() && !this.file.delete()) {
                    // 删不掉就清空内容，语义一致
                    rewrite(new ArrayList<>());
                }
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    /* ---------------- 内部实现 ---------------- */

    private List<AiExperienceRecord> loadAllLocked() {
        List<AiExperienceRecord> out = new ArrayList<>();
        if (!this.file.isFile()) {
            return out;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(this.file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                AiExperienceRecord record = AiExperienceRecord.fromLine(line.trim());
                if (record != null && record.isUsable()) {
                    out.add(record);
                }
            }
        } catch (Throwable ignored) {
            // 读失败就当空库
        }
        return out;
    }

    private int countLines() {
        if (!this.file.isFile()) {
            return 0;
        }
        int lines = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(this.file), StandardCharsets.UTF_8))) {
            while (reader.readLine() != null) {
                lines++;
            }
        } catch (Throwable ignored) {
            return 0;
        }
        return lines;
    }

    private void appendLine(String line) throws Exception {
        try (Writer writer = new OutputStreamWriter(
                new FileOutputStream(this.file, true), StandardCharsets.UTF_8)) {
            writer.write(line);
            writer.write('\n');
        }
    }

    private void rewrite(List<AiExperienceRecord> records) throws Exception {
        ensureParent();
        try (Writer writer = new OutputStreamWriter(
                new FileOutputStream(this.file, false), StandardCharsets.UTF_8)) {
            for (AiExperienceRecord record : records) {
                writer.write(record.toLine());
                writer.write('\n');
            }
        }
    }

    private void ensureParent() {
        File parent = this.file.getParentFile();
        if (parent != null && !parent.isDirectory()) {
            parent.mkdirs();
        }
    }
}
