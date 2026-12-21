package com.corrodinggames.rts.gameFramework.utility;

import java.io.File;

public final class CoreFileSystem {
    private CoreFileSystem() {
    }

    public static File externalStorageDirectory() {
        String configuredPath = System.getProperty("rwx.externalStorage");
        File directory;
        if (configuredPath != null && configuredPath.length() > 0) {
            directory = new File(configuredPath);
        } else {
            // RWX：Android 上 System.getProperty("user.home") 返回 "/"（只读根），
            // 旧逻辑拼出 /.rwx/rustedWarfare/saves，自动存档必然失败（真机日志
            // 19:58:32 "Failed to create directory: /.rwx/..."）。
            // 平台存储已由 AndroidPlatformStorage 注入正确的 getExternalFilesDir(null)，
            // 优先走它；仅在 Koin 尚未初始化/非 Android 时回退到 user.home/.rwx。
            directory = null;
            if (com.corrodinggames.rts.gameFramework.GameEngine.isAndroidPlatform()) {
                try {
                    directory = io.github.rwx.LegacyAssetBridge.storageRootDir();
                } catch (Throwable ignored) {
                    directory = null;
                }
            }
            if (directory == null) {
                directory = new File(System.getProperty("user.home", "."), ".rwx");
            }
        }
        if (!directory.exists()) {
            directory.mkdirs();
        }
        return directory;
    }
}
