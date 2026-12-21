package com.corrodinggames.rts.gameFramework.android.graphics;

import android.graphics.*;
import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.m.*;
import com.corrodinggames.rts.gameFramework.utility.FastArrayList;

import java.util.Iterator;
import java.util.concurrent.locks.Lock;

/* JADX INFO: renamed from: com.corrodinggames.rts.gameFramework.m.co */
/* JADX INFO: loaded from: classes.dex */
public final class DeferredGraphicsRenderer extends AbstractGraphicsRenderer {
    public com.corrodinggames.rts.gameFramework.m.GraphicsContext b;

    /* JADX INFO: renamed from: a */
    GraphicsInterface f755a = new CanvasGraphicsRenderer(null);
    final FastArrayList c = new FastArrayList();
    final ObjectPool d = new ObjectPool(Paint.class);
    final ObjectPool e = new ObjectPool(Rect.class);
    final ObjectPool f = new ObjectPool(RectF.class);
    final ObjectPool g = new ObjectPool(Matrix.class);
    final ObjectPool h = new ObjectPool(FloatHolder.class);
    public FastArrayList i = new FastArrayList();
    final FastArrayList j = new FastArrayList(200);
    int k = 0;
    public volatile boolean l = false;

    public DeferredGraphicsRenderer() {
        this.c.add(this.d);
        this.c.add(this.e);
        this.c.add(this.f);
        this.c.add(this.g);
        this.c.add(this.h);
        for (int i = 0; i < 1000; i++) {
            this.j.add(new CanvasDrawCommand());
        }
    }

    private void d() {
        FastArrayList fastArrayList = this.i;
        if (fastArrayList.size > 0) {
            this.i = new FastArrayList();
            Iterator it = fastArrayList.iterator();
            while (it.hasNext()) {
                ((Lock) it.next()).unlock();
                GameEngine.log("removeAllLocksStillHeld: found lock");
            }
            fastArrayList.clear();
        }
    }

    @Override // com.corrodinggames.rts.gameFramework.m.GraphicsRenderer
    public void a(Canvas canvas) {
        Object[] objArr = this.j.a();
        int i = this.k;
        try {
            // Hardware canvas throws on restore-without-save; game code can rarely record such a frame, so skip the excess restores instead of crashing.
            int baseSaveCount = canvas.getSaveCount();
            int depth = 0;
            int minDepth = 0;
            int firstNegativeIndex = -1;
            int saveTotal = 0;
            int restoreTotal = 0;
            int skippedRestores = 0;
            for (int i2 = 0; i2 < i; i2++) {
                CanvasDrawCommand canvasDrawCommand = (CanvasDrawCommand) objArr[i2];
                // RWX：录制时已标好存取栈变化，回放不再每条做 5 次枚举比较
                byte rwxKind = canvasDrawCommand.rwxDepthKind;
                if (rwxKind > 0) {
                    depth++;
                    saveTotal++;
                } else if (rwxKind < 0) {
                    depth--;
                    restoreTotal++;
                    if (depth < 0) {
                        if (depth < minDepth) {
                            minDepth = depth;
                            if (firstNegativeIndex < 0) {
                                firstNegativeIndex = i2;
                            }
                        }
                        if (canvas.getSaveCount() <= baseSaveCount) {
                            skippedRestores++;
                            continue;
                        }
                    }
                }
                canvasDrawCommand.f761a.a(canvas, canvasDrawCommand);
            }
            if (skippedRestores > 0) {
                StringBuilder sb = new StringBuilder();
                sb.append("CanvasBalanceDiag: frame cmds=").append(i).append(" saves=").append(saveTotal).append(" restores=").append(restoreTotal).append(" skipped=").append(skippedRestores).append(" minDepth=").append(minDepth).append(" firstNegative=").append(firstNegativeIndex).append(" ops around: ");
                int from = Math.max(0, firstNegativeIndex - 12);
                int to = Math.min(i, firstNegativeIndex + 4);
                for (int t = from; t < to; t++) {
                    CanvasDrawCommand c = (CanvasDrawCommand) objArr[t];
                    sb.append("[").append(t).append(":");
                    com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation o = c.f761a;
                    if (o == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.R)
                        sb.append("restore");
                    else if (o == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.V)
                        sb.append("save");
                    else if (o == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.W || o == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.X || o == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.Y || o == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.Z)
                        sb.append("saveLayer");
                    else if (o == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.S)
                        sb.append("restoreToCount");
                    else sb.append("draw");
                    sb.append("]");
                }
                GameEngine.log(sb.toString());
            }
        } finally {
            d();
        }
    }

    @Override // com.corrodinggames.rts.gameFramework.m.GraphicsRenderer
    public final void a() {
        Iterator it = this.c.iterator();
        while (it.hasNext()) {
            ((ObjectPool) it.next()).b = 0;
        }
        this.k = 0;
    }

    private void a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation graphicsOperation, Object obj, Object obj2, Object obj3, Object obj4, Object obj5, Object obj6) {
        if (this.k >= this.j.size) {
            this.j.add(new CanvasDrawCommand());
        }
        CanvasDrawCommand canvasDrawCommand = (CanvasDrawCommand) this.j.a()[this.k];
        canvasDrawCommand.f761a = graphicsOperation;
        canvasDrawCommand.rwxDepthKind = rwxDepthKind(graphicsOperation);
        Object[] objArr = canvasDrawCommand.b;
        objArr[0] = obj;
        objArr[1] = obj2;
        objArr[2] = obj3;
        objArr[3] = obj4;
        objArr[4] = obj5;
        objArr[5] = obj6;
        this.k++;
    }

    private void a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation graphicsOperation, Object obj, Object obj2, Object obj3, Object obj4) {
        if (this.k >= this.j.size) {
            this.j.add(new CanvasDrawCommand());
        }
        CanvasDrawCommand canvasDrawCommand = (CanvasDrawCommand) this.j.a()[this.k];
        canvasDrawCommand.f761a = graphicsOperation;
        canvasDrawCommand.rwxDepthKind = rwxDepthKind(graphicsOperation);
        Object[] objArr = canvasDrawCommand.b;
        objArr[0] = obj;
        objArr[1] = obj2;
        objArr[2] = obj3;
        objArr[3] = obj4;
        this.k++;
    }

    private void a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation graphicsOperation, Object obj, Object obj2) {
        if (this.k >= this.j.size) {
            this.j.add(new CanvasDrawCommand());
        }
        CanvasDrawCommand canvasDrawCommand = (CanvasDrawCommand) this.j.a()[this.k];
        canvasDrawCommand.f761a = graphicsOperation;
        canvasDrawCommand.rwxDepthKind = rwxDepthKind(graphicsOperation);
        Object[] objArr = canvasDrawCommand.b;
        objArr[0] = obj;
        objArr[1] = obj2;
        this.k++;
    }

    private static byte rwxDepthKind(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation op) {
        if (op == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.R) {
            return -1;
        }
        if (op == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.V
                || op == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.W
                || op == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.X
                || op == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.Y
                || op == com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.Z) {
            return 1;
        }
        return 0;
    }

    private CanvasDrawCommand a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation graphicsOperation) {
        FastArrayList fastArrayList = this.j;
        if (this.k >= fastArrayList.size) {
            fastArrayList.add(new CanvasDrawCommand());
        }
        CanvasDrawCommand canvasDrawCommand = (CanvasDrawCommand) fastArrayList.a()[this.k];
        canvasDrawCommand.f761a = graphicsOperation;
        canvasDrawCommand.rwxDepthKind = rwxDepthKind(graphicsOperation);
        this.k++;
        return canvasDrawCommand;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(boolean z) {
        this.l = z;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final boolean c() {
        return this.l;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float f, float f2, float f3, float f4, Region.Op op) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.c);
        rwxCmd.c = f;
        rwxCmd.d = f2;
        rwxCmd.e = f3;
        rwxCmd.f = f4;
        rwxCmd.b[0] = op;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float f, float f2, float f3, float f4) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.d);
        rwxCmd.c = f;
        rwxCmd.d = f2;
        rwxCmd.e = f3;
        rwxCmd.f = f4;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(int i, int i2, int i3, int i4) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.e);
        rwxCmd.p = i;
        rwxCmd.q = i2;
        rwxCmd.r = i3;
        rwxCmd.s = i4;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Rect rect, Region.Op op) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.f, this.e.a(rect), op, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Rect rect) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.g, this.e.a(rect), (Object) null, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(RectF rectF, Region.Op op) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.h, this.f.a(rectF), op, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(RectF rectF) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.i, this.f.a(rectF), (Object) null, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Matrix matrix) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.j, this.g.a(matrix), (Object) null, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(int i, int i2, int i3, int i4) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.k);
        rwxCmd.p = i;
        rwxCmd.q = i2;
        rwxCmd.r = i3;
        rwxCmd.s = i4;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(RectF rectF, float f, float f2, boolean z, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.l);
        rwxCmd.b[0] = this.f.a(rectF);
        rwxCmd.rwxBool = z;
        rwxCmd.b[2] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(UnitTexture unitTexture, float f, float f2, Paint paint) {
        if (!(paint instanceof UniquePaint)) {
            paint = this.d.a(paint);
        }
        CanvasDrawCommand canvasDrawCommandA = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.m);
        canvasDrawCommandA.b[0] = GraphicsUtils.a(unitTexture);
        canvasDrawCommandA.c = f;
        canvasDrawCommandA.d = f2;
        canvasDrawCommandA.b[1] = paint;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(UnitTexture unitTexture, Matrix matrix, Paint paint) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.n, GraphicsUtils.a(unitTexture), this.g.a(matrix), !(paint instanceof UniquePaint) ? this.d.a(paint) : paint, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(UnitTexture unitTexture, Rect rect, Rect rect2, Paint paint) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.o, GraphicsUtils.a(unitTexture), this.e.a(rect), this.e.a(rect2), !(paint instanceof UniquePaint) ? this.d.a(paint) : paint);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(UnitTexture unitTexture, Rect rect, RectF rectF, Paint paint) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.p, GraphicsUtils.a(unitTexture), this.e.a(rect), this.f.a(rectF), !(paint instanceof UniquePaint) ? this.d.a(paint) : paint);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(int[] iArr, int i, int i2, float f, float f2, int i3, int i4, boolean z, Paint paint) {
        throw new RuntimeException("Not supported");
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(int[] iArr, int i, int i2, int i3, int i4, int i5, int i6, boolean z, Paint paint) {
        throw new RuntimeException("Not supported");
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(UnitTexture unitTexture, int i, int i2, float[] fArr, int i3, int[] iArr, int i4, Paint paint) {
        throw new RuntimeException("Not supported");
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float f, float f2, float f3, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.q);
        rwxCmd.b[0] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.c = f;
        rwxCmd.d = f2;
        rwxCmd.e = f3;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(int i, PorterDuff.Mode mode) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.r);
        rwxCmd.b[0] = mode;
        rwxCmd.p = i;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(int i) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.s);
        rwxCmd.p = i;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float f, float f2, float f3, float f4, Paint paint) {
        if (!(paint instanceof UniquePaint)) {
            paint = this.d.a(paint);
        }
        CanvasDrawCommand canvasDrawCommandA = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.t);
        canvasDrawCommandA.c = f;
        canvasDrawCommandA.d = f2;
        canvasDrawCommandA.e = f3;
        canvasDrawCommandA.f = f4;
        canvasDrawCommandA.b[0] = paint;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float[] fArr, int i, int i2, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.u);
        rwxCmd.b[0] = fArr;
        rwxCmd.b[1] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.p = i;
        rwxCmd.q = i2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float[] fArr, Paint paint) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.v, fArr, !(paint instanceof UniquePaint) ? this.d.a(paint) : paint, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(RectF rectF, Paint paint) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.w, this.f.a(rectF), !(paint instanceof UniquePaint) ? this.d.a(paint) : paint, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Paint paint) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.x, !(paint instanceof UniquePaint) ? this.d.a(paint) : paint, (Object) null, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Path path, Paint paint) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.y, path, !(paint instanceof UniquePaint) ? this.d.a(paint) : paint, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Picture picture, Rect rect) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.z, picture, this.e.a(rect), (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Picture picture, RectF rectF) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.A, picture, this.f.a(rectF), (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Picture picture) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.B, picture, (Object) null, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float f, float f2, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.C);
        rwxCmd.b[0] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(float[] fArr, int i, int i2, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.D);
        rwxCmd.b[0] = fArr;
        rwxCmd.b[1] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.p = i;
        rwxCmd.q = i2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(float[] fArr, Paint paint) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.E, fArr, !(paint instanceof UniquePaint) ? this.d.a(paint) : paint, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(char[] cArr, int i, int i2, float[] fArr, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.F);
        rwxCmd.b[0] = cArr;
        rwxCmd.b[1] = fArr;
        rwxCmd.b[2] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.p = i;
        rwxCmd.q = i2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(String str, float[] fArr, Paint paint) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.G, str, fArr, !(paint instanceof UniquePaint) ? this.d.a(paint) : paint, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(int i, int i2, int i3) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.H);
        rwxCmd.p = i;
        rwxCmd.q = i2;
        rwxCmd.r = i3;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(float f, float f2, float f3, float f4, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.I);
        rwxCmd.c = f;
        rwxCmd.d = f2;
        rwxCmd.e = f3;
        rwxCmd.f = f4;
        rwxCmd.b[0] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Rect rect, Paint paint) {
        Rect rectA = this.e.a(rect);
        if (!(paint instanceof UniquePaint)) {
            paint = this.d.a(paint);
        }
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.J, rectA, paint);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(RectF rectF, Paint paint) {
        RectF rectFA = this.f.a(rectF);
        if (!(paint instanceof UniquePaint)) {
            paint = this.d.a(paint);
        }
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.K, rectFA, paint);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(RectF rectF, float f, float f2, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.L);
        rwxCmd.b[0] = this.f.a(rectF);
        rwxCmd.b[1] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(char[] cArr, int i, int i2, float f, float f2, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.M);
        rwxCmd.b[0] = cArr;
        rwxCmd.b[1] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.p = i;
        rwxCmd.q = i2;
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(CharSequence charSequence, int i, int i2, float f, float f2, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.N);
        rwxCmd.b[0] = charSequence;
        rwxCmd.b[1] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.p = i;
        rwxCmd.q = i2;
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(String str, float f, float f2, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.O);
        rwxCmd.b[0] = str;
        rwxCmd.b[1] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(String str, int i, int i2, float f, float f2, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.P);
        rwxCmd.b[0] = str;
        rwxCmd.b[1] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.p = i;
        rwxCmd.q = i2;
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(char[] cArr, int i, int i2, Path path, float f, float f2, Paint paint) {
        throw new RuntimeException("Not supported");
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(String str, Path path, float f, float f2, Paint paint) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.Q);
        rwxCmd.b[0] = str;
        rwxCmd.b[1] = path;
        rwxCmd.b[2] = !(paint instanceof UniquePaint) ? this.d.a(paint) : paint;
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Canvas.VertexMode vertexMode, int i, float[] fArr, int i2, float[] fArr2, int i3, int[] iArr, int i4, short[] sArr, int i5, int i6, Paint paint) {
        throw new RuntimeException("Not used");
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a_() {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.R);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(int i) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.S);
        rwxCmd.p = i;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float f) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.T).c = f;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float f, float f2, float f3) {
        CanvasDrawCommand canvasDrawCommandA = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.U);
        canvasDrawCommandA.c = f;
        canvasDrawCommandA.d = f2;
        canvasDrawCommandA.e = f3;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b() {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.V);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(float f, float f2) {
        CanvasDrawCommand canvasDrawCommandA = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.aa);
        canvasDrawCommandA.c = f;
        canvasDrawCommandA.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(float f, float f2, float f3, float f4) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.ab, this.h.a(f), this.h.a(f2), this.h.a(f3), this.h.a(f4));
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(UnitTexture unitTexture) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.ac, unitTexture.b(), (Object) null, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void c(int i) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.ad);
        rwxCmd.p = i;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(DrawFilter drawFilter) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.ae, drawFilter, (Object) null, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(Matrix matrix) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.af, this.g.a(matrix), (Object) null, (Object) null, (Object) null, (Object) null, (Object) null);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(float f, float f2) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.ag);
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void c(float f, float f2) {
        CanvasDrawCommand rwxCmd = a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.ah);
        rwxCmd.c = f;
        rwxCmd.d = f2;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(GraphicsOperation graphicsOperation) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.ai, this, graphicsOperation);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Bitmap bitmap) {
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void a(Lock lock) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.ak, this, lock);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final void b(Lock lock) {
        a(com.corrodinggames.rts.gameFramework.android.graphics.opengl.GraphicsOperation.al, this, lock);
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final boolean a(C0009fo c0009fo) {
        return false;
    }

    @Override // com.corrodinggames.rts.gameFramework.android.graphics.GraphicsInterface
    public final boolean b(C0009fo c0009fo) {
        return false;
    }
}
