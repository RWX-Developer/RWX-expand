package com.corrodinggames.rts.gameFramework.m;

/* JADX INFO: renamed from: com.corrodinggames.rts.gameFramework.m.fe */
/* JADX INFO: loaded from: classes.dex */
public final class CanvasDrawCommand {

    /* JADX INFO: renamed from: a, reason: collision with root package name */
    public com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation f761a;
    public Object[] b = new Object[6];
    public float c;
    public float d;
    public float e;
    public float f;
    // RWX：int 参数改放固定字段，去掉录制时的 Integer 装箱
    public int p;
    public int q;
    public int r;
    public int s;
    // RWX：boolean 参数走原始字段，去掉录制时 Boolean.valueOf 装箱
    public boolean rwxBool;
    // RWX：录制时预算好的存取栈变化：1=save/saveLayer，-1=restore，0=其它
    public byte rwxDepthKind;
}
