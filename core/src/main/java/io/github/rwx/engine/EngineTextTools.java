package io.github.rwx.engine;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * RWX 2026-12-24：引擎阶段 1 结构性重构——从 {@code GameEngine} 抽离纯静态文本/异常/时间工具。
 *
 * <p>这些方法均为无状态纯函数：不访问 {@code GameEngine} 的实例字段或静态可变状态，
 * 也不依赖任何反编译类的静态初始化（原版用 {@code VariableScope.nullOrMissingString}
 * 表示空串，这里直接以 {@code ""} 等价替代）。实现逐字搬移自 {@code GameEngine}，
 * 后者保留同名委托转发，因此所有既有调用方（含 JADX 反编译代码、方法引用、反射）行为逐位一致。
 */
public final class EngineTextTools {
    private EngineTextTools() {
    }

    /** 原 GameEngine.getCurrentTimeMillis()。 */
    public static long getCurrentTimeMillis() {
        return System.currentTimeMillis();
    }

    /** 原 GameEngine.hasTimeElapsed(long, long)。 */
    public static final boolean hasTimeElapsed(long j, long j2) {
        long currentTimeMillis = getCurrentTimeMillis();
        if (j + j2 < currentTimeMillis || currentTimeMillis < j - 1000) {
            return true;
        }
        return false;
    }

    /** 原 GameEngine.getStackTrace()。 */
    public static String getStackTrace() {
        String str = "";
        for (StackTraceElement stackTraceElement : new Throwable().getStackTrace()) {
            str = str + stackTraceElement.toString() + "\n";
        }
        return str;
    }

    /** 原 GameEngine.getStackTrace(Throwable)。 */
    public static String getStackTrace(Throwable th) {
        StringWriter stringWriter = new StringWriter();
        PrintWriter printWriter = new PrintWriter(stringWriter);
        th.printStackTrace(printWriter);
        String string = stringWriter.toString();
        printWriter.close();
        return string;
    }

    /** 原 GameEngine.getSimpleExceptionMessage(Throwable)。 */
    public static String getSimpleExceptionMessage(Throwable th) {
        String strReplace;
        Throwable th2;
        String message = th.getMessage();
        if (message == null) {
            strReplace = th.getClass().getName();
        } else {
            strReplace = message.replace("java.lang.RuntimeException: ", "").replace("java.lang.RuntimeException: ", "");
        }
        Throwable th3 = th;
        while (true) {
            th2 = th3;
            if (th2 == null) {
                break;
            }
            Throwable cause = th2.getCause();
            if (cause == null || cause == th || cause == th2) {
                break;
            }
            th3 = cause;
        }
        if (th2 != null && th2 != th) {
            String message2 = th2.getMessage();
            if (message2 == null) {
                message2 = th2.getClass().getName();
            }
            if (!message2.equals(strReplace)) {
                strReplace = strReplace + " caused by (" + message2 + ")";
            }
        }
        return strReplace;
    }

    /** 原 GameEngine.getModifierString(int)。 */
    public static String getModifierString(int i) {
        String str = "";
        if ((i & 2) != 0) {
            str = str + "shift+";
        }
        if ((i & 1) != 0) {
            str = str + "ctrl+";
        }
        if ((i & 4) != 0) {
            str = str + "alt+";
        }
        return str;
    }

    /** 原 GameEngine.getParentDirectory(String)。 */
    public static String getParentDirectory(String str) {
        int iLastIndexOf = str.lastIndexOf("/");
        if (iLastIndexOf == -1) {
            iLastIndexOf = str.length();
        }
        return str.substring(0, iLastIndexOf);
    }

    /** 原 GameEngine.getFilename(String)。 */
    public static String getFilename(String str) {
        int i;
        int iLastIndexOf = str.lastIndexOf("/");
        if (iLastIndexOf == -1) {
            i = 0;
        } else {
            i = iLastIndexOf + 1;
        }
        return str.substring(i);
    }

    /** 原 GameEngine.printMemoryInfo()。 */
    public static void printMemoryInfo() {
        System.out.println("Free memory (bytes): " + Runtime.getRuntime().freeMemory());
        long jMaxMemory = Runtime.getRuntime().maxMemory();
        System.out.println("Maximum memory (bytes): " + (jMaxMemory == Long.MAX_VALUE ? "no limit" : Long.valueOf(jMaxMemory)));
        System.out.println("Total memory (bytes): " + Runtime.getRuntime().totalMemory());
    }
}
