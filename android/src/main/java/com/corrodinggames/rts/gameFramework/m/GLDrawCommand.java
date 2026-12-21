package com.corrodinggames.rts.gameFramework.m;

import com.corrodinggames.rts.gameFramework.android.graphics.DeferredGraphicsInterface;
import com.corrodinggames.rts.gameFramework.android.graphics.opengl.CanvasDrawOperation;

/* JADX INFO: renamed from: com.corrodinggames.rts.gameFramework.m.cm */
/* JADX INFO: loaded from: classes.dex */
public final class GLDrawCommand {

    /* JADX INFO: renamed from: a, reason: collision with root package name */
    public CanvasDrawOperation f753a;
    // RWX：原为 8 槽，但 drawBitmap(int[]..) 回放需要 objArr[8]（第 9 个参数），
    // 扩到 9 避免潜在越界；新加的原始字段路径不再依赖高位槽。
    public Object[] b = new Object[9];
    public float c;
    public float d;
    public float e;
    public float f;
    // RWX：int 参数改放固定字段，去掉录制时的 Integer 装箱
    public int p;
    public int q;
    public int r;
    public int s;
    // RWX：drawBitmap(int[]...) / drawBitmapMesh 的额外 int 与 boolean 参数，
    // 去掉录制时 Integer.valueOf/Boolean.valueOf 装箱（每帧热路径）。
    public int t;
    public int u;
    public int v;
    public boolean rwxBool;
    public final /* synthetic */ DeferredGraphicsInterface g;

    public GLDrawCommand(DeferredGraphicsInterface deferredGraphicsInterface) {
        this.g = deferredGraphicsInterface;
    }
}
