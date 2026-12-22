package com.kaiserdev.geminitrigger;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import java.util.ArrayList;
import java.util.List;

/**
 * Vivo OriginOS-inspired AI Photo Eraser Canvas View:
 * - Mode 0: SMART SELECT (1-finger tap OR luminous lasso circle/slash -> SlimSAM-77 snaps to exact contour)
 * - Mode 1: BRUSH / MASK ERASER (smooth Bezier stroke + PorterDuff.CLEAR mask trimmer + live cursor)
 * - Mode 2: PASSERS-BY (displays YOLOX + SlimSAM selectable silhouettes; tap any person to toggle!)
 * - Iridescent animated cyan/sapphire/violet mask shimmer + starry nebula particles during LaMa inference
 * - Smooth 420ms crossfade reveal after inpainting (no harsh pop-in)
 * - 2-finger pinch-to-zoom (1x..6x) & pan in all modes + hold-to-compare Original
 */
public class AiEraserCanvasView extends View {

    public static final int MODE_SMART = 0;
    public static final int MODE_BRUSH = 1;
    public static final int MODE_PEOPLE = 2;
    public static final int MODE_VIEW_ONLY = 3;

    public static final int MASK_TINT_ERASE = 0;   // Cyan/sapphire (erasing)
    public static final int MASK_TINT_KEEP = 1;    // Emerald/mint (subject kept in Scene Swap)
    public static final int MASK_TINT_REPLACE = 2; // Violet/magenta (generative replace)

    public interface InteractionListener {
        void onMaskChanged(boolean hasMask);
        void onSmartStrokeCompleted(List<float[]> strokePointsImg);
        void onBrushStrokeCompleted(boolean hasMask);
        void onPersonToggled(int selectedCount);
    }

    private final float dp;
    private Bitmap displayBitmap;
    private Bitmap originalBitmap;
    private Bitmap revealFromBitmap;
    private float revealAlpha = 1f;
    private ValueAnimator revealAnimator;

    private Bitmap maskBitmap;
    private Canvas maskCanvas;
    private boolean hasMaskPixels = false;

    private int currentMode = MODE_SMART;
    private int maskTintMode = MASK_TINT_ERASE;
    private boolean brushEraseMask = false; // true = trim mask (Ластик маски)
    private RectF faceLockOverlayImg = null;

    // Passers-by selectable people overlays
    private final List<AiSmartSegmenter.DetectedPerson> detectedPeople = new ArrayList<AiSmartSegmenter.DetectedPerson>();

    // Viewport transform (image -> view)
    private final Matrix drawMatrix = new Matrix();
    private final Matrix invMatrix = new Matrix();
    private float baseScale = 1f;
    private float userScale = 1f;
    private float panX = 0f;
    private float panY = 0f;

    // Brush & Smart Lasso state
    private float brushDp = 28f;
    private final Paint brushPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint maskTrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint maskShimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lassoGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lassoCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cursorFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cursorRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeTxtPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint personKeepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint compareTagBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint compareTagTxtPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path activePathImg = new Path();
    private final Path activeLassoView = new Path();
    private final List<float[]> smartStrokeImg = new ArrayList<float[]>();
    private boolean isDragging = false;
    private boolean multiTouchActive = false;
    private float lastImgX, lastImgY;
    private float lastViewX, lastViewY;
    private float activeTouchViewX = -1f, activeTouchViewY = -1f;
    private boolean showCenterBrushPreview = false;

    // Tap ripple feedback in Smart Select mode
    private float rippleViewX = -1f, rippleViewY = -1f;
    private long rippleStartMs = 0L;

    private boolean comparingOriginal = false;
    private boolean splitCompareMode = false;
    private float splitFraction = 0.5f;
    private boolean draggingSplitHandle = false;
    private boolean processing = false;
    private long animStartMs = 0L;

    // Multi-step mask undo/redo stack (for brush & smart selection edits before applying AI)
    private static final int MAX_MASK_HISTORY = 6;
    private final List<Bitmap> maskUndoStack = new ArrayList<Bitmap>();
    private final List<Bitmap> maskRedoStack = new ArrayList<Bitmap>();
    private final Paint splitLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint splitHandleBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint splitHandleRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint splitArrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Deterministic star seeds for Vivo-like shimmer dissolve
    private final float[] starX = new float[42];
    private final float[] starY = new float[42];
    private final float[] starPhase = new float[42];
    private final float[] starSize = new float[42];

    private final ScaleGestureDetector scaleDetector;
    private float lastFocusX, lastFocusY;
    private InteractionListener listener;

    public AiEraserCanvasView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        setLayerType(LAYER_TYPE_SOFTWARE, null);

        brushPaint.setColor(0xFFFFFFFF);
        brushPaint.setStyle(Paint.Style.STROKE);
        brushPaint.setStrokeCap(Paint.Cap.ROUND);
        brushPaint.setStrokeJoin(Paint.Join.ROUND);

        maskTrimPaint.setColor(0x00000000);
        maskTrimPaint.setStyle(Paint.Style.STROKE);
        maskTrimPaint.setStrokeCap(Paint.Cap.ROUND);
        maskTrimPaint.setStrokeJoin(Paint.Join.ROUND);
        maskTrimPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));

        lassoGlowPaint.setStyle(Paint.Style.STROKE);
        lassoGlowPaint.setStrokeCap(Paint.Cap.ROUND);
        lassoGlowPaint.setStrokeJoin(Paint.Join.ROUND);
        lassoGlowPaint.setStrokeWidth(11f * dp);
        lassoGlowPaint.setColor(0x6667E8F9);

        lassoCorePaint.setStyle(Paint.Style.STROKE);
        lassoCorePaint.setStrokeCap(Paint.Cap.ROUND);
        lassoCorePaint.setStrokeJoin(Paint.Join.ROUND);
        lassoCorePaint.setStrokeWidth(3.2f * dp);
        lassoCorePaint.setColor(0xFFF0FDFF);
        lassoCorePaint.setPathEffect(new DashPathEffect(new float[]{10f * dp, 6f * dp}, 0f));

        cursorFillPaint.setStyle(Paint.Style.FILL);
        cursorFillPaint.setColor(0x3067E8F9);

        cursorRingPaint.setStyle(Paint.Style.STROKE);
        cursorRingPaint.setStrokeWidth(1.8f * dp);
        cursorRingPaint.setColor(0xE867E8F9);

        ripplePaint.setStyle(Paint.Style.STROKE);
        ripplePaint.setStrokeWidth(2.4f * dp);

        personKeepPaint.setStyle(Paint.Style.STROKE);
        personKeepPaint.setStrokeWidth(2f * dp);
        personKeepPaint.setColor(0x88E2E8F0);
        personKeepPaint.setPathEffect(new DashPathEffect(new float[]{7f * dp, 5f * dp}, 0f));

        badgeBgPaint.setStyle(Paint.Style.FILL);
        badgeTxtPaint.setColor(Color.WHITE);
        badgeTxtPaint.setTextSize(11.5f * dp);
        badgeTxtPaint.setTextAlign(Paint.Align.CENTER);
        badgeTxtPaint.setTypeface(AppTypography.bold(context));

        compareTagBgPaint.setColor(0xCC0A0E17);
        compareTagTxtPaint.setColor(EliteUiComponents.COL_CYAN_ICE);
        compareTagTxtPaint.setTextSize(11.5f * dp);
        compareTagTxtPaint.setTextAlign(Paint.Align.CENTER);
        compareTagTxtPaint.setTypeface(AppTypography.monoSemiBold(context));

        splitLinePaint.setStyle(Paint.Style.STROKE);
        splitLinePaint.setStrokeWidth(2.2f * dp);
        splitLinePaint.setColor(0xF0FFFFFF);

        splitHandleBgPaint.setStyle(Paint.Style.FILL);
        splitHandleBgPaint.setColor(0xE60B101B);

        splitHandleRingPaint.setStyle(Paint.Style.STROKE);
        splitHandleRingPaint.setStrokeWidth(2f * dp);
        splitHandleRingPaint.setColor(0xFF67E8F9);

        splitArrowPaint.setColor(Color.WHITE);
        splitArrowPaint.setTextSize(12f * dp);
        splitArrowPaint.setTextAlign(Paint.Align.CENTER);
        splitArrowPaint.setTypeface(AppTypography.bold(context));

        // Seed shimmering particles deterministically
        int seed = 1337;
        for (int i = 0; i < starX.length; i++) {
            seed = seed * 1103515245 + 12345;
            starX[i] = ((seed >>> 16) & 0x7FFF) / 32767f;
            seed = seed * 1103515245 + 12345;
            starY[i] = ((seed >>> 16) & 0x7FFF) / 32767f;
            seed = seed * 1103515245 + 12345;
            starPhase[i] = ((seed >>> 16) & 0x7FFF) / 32767f * 6.283f;
            seed = seed * 1103515245 + 12345;
            starSize[i] = (1.6f + (((seed >>> 16) & 0x7FFF) / 32767f) * 3.0f) * dp;
        }

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector detector) {
                multiTouchActive = true;
                isDragging = false;
                activeLassoView.reset();
                smartStrokeImg.clear();
                lastFocusX = detector.getFocusX();
                lastFocusY = detector.getFocusY();
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                float prevScale = userScale;
                userScale = Math.max(1f, Math.min(6f, userScale * factor));
                float applied = userScale / prevScale;

                float fx = detector.getFocusX();
                float fy = detector.getFocusY();
                float cx = getWidth() * 0.5f;
                float cy = getHeight() * 0.5f;

                panX = (panX - (fx - cx)) * applied + (fx - cx) + (fx - lastFocusX);
                panY = (panY - (fy - cy)) * applied + (fy - cy) + (fy - lastFocusY);
                lastFocusX = fx;
                lastFocusY = fy;

                clampPan();
                rebuildMatrix();
                invalidate();
                return true;
            }
        });
    }

    public void setInteractionListener(InteractionListener l) {
        this.listener = l;
    }

    public void setMode(int mode) {
        this.currentMode = mode;
        this.activeLassoView.reset();
        this.smartStrokeImg.clear();
        this.isDragging = false;
        invalidate();
    }

    public void setMaskTintMode(int tintMode) {
        if (this.maskTintMode != tintMode) {
            this.maskTintMode = tintMode;
            invalidate();
        }
    }

    public void setFaceLockOverlayRect(RectF faceBoxImg) {
        this.faceLockOverlayImg = faceBoxImg != null ? new RectF(faceBoxImg) : null;
        invalidate();
    }

    public void setSmartMask(Bitmap segMask) {
        if (maskBitmap == null || maskCanvas == null) return;
        snapshotMaskForUndo();
        maskBitmap.eraseColor(Color.TRANSPARENT);
        if (segMask == null) {
            hasMaskPixels = false;
            if (listener != null) listener.onMaskChanged(false);
            invalidate();
            return;
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        maskCanvas.drawBitmap(segMask,
                new Rect(0, 0, segMask.getWidth(), segMask.getHeight()),
                new Rect(0, 0, maskBitmap.getWidth(), maskBitmap.getHeight()), p);
        hasMaskPixels = true;
        animStartMs = SystemClock.uptimeMillis();
        if (listener != null) listener.onMaskChanged(true);
        invalidate();
    }

    public int getMode() {
        return currentMode;
    }

    public void setBrushEraseMask(boolean eraseMask) {
        this.brushEraseMask = eraseMask;
        invalidate();
    }

    public boolean isBrushEraseMask() {
        return brushEraseMask;
    }

    public void setBitmaps(Bitmap current, Bitmap original, boolean resetViewport, boolean animateReveal) {
        if (animateReveal && this.displayBitmap != null && current != null
                && this.displayBitmap != current && !this.displayBitmap.isRecycled()) {
            startRevealAnimation(this.displayBitmap);
        } else {
            cancelRevealAnimation();
        }
        this.displayBitmap = current;
        this.originalBitmap = original;
        clearMaskHistory();
        if (current == null || original == null || current == original) {
            this.splitCompareMode = false;
        }
        if (current != null) {
            if (maskBitmap == null
                    || maskBitmap.getWidth() != current.getWidth()
                    || maskBitmap.getHeight() != current.getHeight()) {
                if (maskBitmap != null) maskBitmap.recycle();
                maskBitmap = Bitmap.createBitmap(current.getWidth(), current.getHeight(), Bitmap.Config.ARGB_8888);
                maskCanvas = new Canvas(maskBitmap);
            } else {
                maskBitmap.eraseColor(Color.TRANSPARENT);
            }
            hasMaskPixels = false;
            if (resetViewport) {
                userScale = 1f;
                panX = 0f;
                panY = 0f;
            }
            rebuildMatrix();
        } else {
            clearPeopleInternal();
            hasMaskPixels = false;
        }
        if (listener != null) listener.onMaskChanged(false);
        invalidate();
    }

    private void startRevealAnimation(Bitmap prevBmp) {
        cancelRevealAnimation();
        try {
            revealFromBitmap = prevBmp.copy(Bitmap.Config.ARGB_8888, false);
        } catch (Throwable ignored) {
            revealFromBitmap = null;
            return;
        }
        revealAlpha = 0f;
        revealAnimator = ValueAnimator.ofFloat(0f, 1f);
        revealAnimator.setDuration(420L);
        revealAnimator.setInterpolator(new DecelerateInterpolator(1.6f));
        revealAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                revealAlpha = (Float) animation.getAnimatedValue();
                if (revealAlpha >= 0.999f && revealFromBitmap != null) {
                    revealFromBitmap.recycle();
                    revealFromBitmap = null;
                }
                invalidate();
            }
        });
        revealAnimator.start();
    }

    private void cancelRevealAnimation() {
        if (revealAnimator != null) {
            revealAnimator.cancel();
            revealAnimator = null;
        }
        if (revealFromBitmap != null) {
            revealFromBitmap.recycle();
            revealFromBitmap = null;
        }
        revealAlpha = 1f;
    }

    public void setDetectedPeople(List<AiSmartSegmenter.DetectedPerson> people) {
        clearPeopleInternal();
        if (people != null) {
            detectedPeople.addAll(people);
        }
        rebuildMaskFromSelectedPeople();
        invalidate();
    }

    public void clearDetectedPeople() {
        clearPeopleInternal();
        invalidate();
    }

    private void clearPeopleInternal() {
        for (AiSmartSegmenter.DetectedPerson p : detectedPeople) {
            if (p.maskBitmap != null && !p.maskBitmap.isRecycled()) {
                p.maskBitmap.recycle();
            }
        }
        detectedPeople.clear();
    }

    public int getSelectedPeopleCount() {
        int c = 0;
        for (AiSmartSegmenter.DetectedPerson p : detectedPeople) {
            if (p.selected) c++;
        }
        return c;
    }

    public int getTotalPeopleCount() {
        return detectedPeople.size();
    }

    private void rebuildMaskFromSelectedPeople() {
        if (maskBitmap == null || maskCanvas == null) return;
        maskBitmap.eraseColor(Color.TRANSPARENT);
        boolean any = false;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        for (AiSmartSegmenter.DetectedPerson dpObj : detectedPeople) {
            if (dpObj.selected && dpObj.maskBitmap != null && !dpObj.maskBitmap.isRecycled()) {
                maskCanvas.drawBitmap(dpObj.maskBitmap, 0f, 0f, p);
                any = true;
            }
        }
        hasMaskPixels = any;
        if (listener != null) {
            listener.onMaskChanged(hasMaskPixels);
        }
    }

    /**
     * Merges a newly segmented SlimSAM mask into the active maskBitmap (additive selection).
     */
    public void addSmartMask(Bitmap segMask) {
        if (segMask == null || maskBitmap == null || maskCanvas == null) return;
        snapshotMaskForUndo();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        maskCanvas.drawBitmap(segMask,
                new Rect(0, 0, segMask.getWidth(), segMask.getHeight()),
                new Rect(0, 0, maskBitmap.getWidth(), maskBitmap.getHeight()), p);
        hasMaskPixels = true;
        animStartMs = SystemClock.uptimeMillis();
        if (listener != null) listener.onMaskChanged(true);
        invalidate();
    }

    private void snapshotMaskForUndo() {
        if (maskBitmap == null || maskBitmap.isRecycled()) return;
        try {
            Bitmap snap = maskBitmap.copy(Bitmap.Config.ARGB_8888, false);
            if (snap != null) {
                maskUndoStack.add(snap);
                while (maskUndoStack.size() > MAX_MASK_HISTORY) {
                    Bitmap old = maskUndoStack.remove(0);
                    if (old != null && !old.isRecycled()) old.recycle();
                }
                clearMaskRedo();
            }
        } catch (Throwable ignored) {
        }
    }

    private void clearMaskRedo() {
        for (Bitmap b : maskRedoStack) {
            if (b != null && !b.isRecycled()) b.recycle();
        }
        maskRedoStack.clear();
    }

    private void clearMaskHistory() {
        for (Bitmap b : maskUndoStack) {
            if (b != null && !b.isRecycled()) b.recycle();
        }
        maskUndoStack.clear();
        clearMaskRedo();
    }

    public boolean canUndoMask() {
        return !maskUndoStack.isEmpty();
    }

    public boolean canRedoMask() {
        return !maskRedoStack.isEmpty();
    }

    public boolean undoMask() {
        if (maskUndoStack.isEmpty() || maskBitmap == null || maskCanvas == null) return false;
        try {
            Bitmap curSnap = maskBitmap.copy(Bitmap.Config.ARGB_8888, false);
            if (curSnap != null) {
                maskRedoStack.add(curSnap);
                while (maskRedoStack.size() > MAX_MASK_HISTORY) {
                    Bitmap old = maskRedoStack.remove(0);
                    if (old != null && !old.isRecycled()) old.recycle();
                }
            }
        } catch (Throwable ignored) {
        }
        Bitmap prev = maskUndoStack.remove(maskUndoStack.size() - 1);
        maskBitmap.eraseColor(Color.TRANSPARENT);
        if (prev != null && !prev.isRecycled()) {
            maskCanvas.drawBitmap(prev, 0f, 0f, null);
            prev.recycle();
        }
        hasMaskPixels = checkAnyMaskPixels();
        if (listener != null) listener.onMaskChanged(hasMaskPixels);
        invalidate();
        return true;
    }

    public boolean redoMask() {
        if (maskRedoStack.isEmpty() || maskBitmap == null || maskCanvas == null) return false;
        try {
            Bitmap curSnap = maskBitmap.copy(Bitmap.Config.ARGB_8888, false);
            if (curSnap != null) {
                maskUndoStack.add(curSnap);
                while (maskUndoStack.size() > MAX_MASK_HISTORY) {
                    Bitmap old = maskUndoStack.remove(0);
                    if (old != null && !old.isRecycled()) old.recycle();
                }
            }
        } catch (Throwable ignored) {
        }
        Bitmap next = maskRedoStack.remove(maskRedoStack.size() - 1);
        maskBitmap.eraseColor(Color.TRANSPARENT);
        if (next != null && !next.isRecycled()) {
            maskCanvas.drawBitmap(next, 0f, 0f, null);
            next.recycle();
        }
        hasMaskPixels = checkAnyMaskPixels();
        if (listener != null) listener.onMaskChanged(hasMaskPixels);
        invalidate();
        return true;
    }

    public void setSplitCompareMode(boolean enabled) {
        boolean next = enabled && originalBitmap != null && displayBitmap != null
                && !originalBitmap.isRecycled() && !displayBitmap.isRecycled()
                && originalBitmap != displayBitmap;
        if (this.splitCompareMode != next) {
            this.splitCompareMode = next;
            if (next) {
                this.comparingOriginal = false;
                this.splitFraction = 0.5f;
            }
            this.draggingSplitHandle = false;
            invalidate();
        }
    }

    public boolean isSplitCompareMode() {
        return splitCompareMode;
    }

    public void setBrushDp(float dpVal) {
        this.brushDp = Math.max(8f, Math.min(72f, dpVal));
        invalidate();
    }

    public void setShowCenterBrushPreview(boolean show) {
        this.showCenterBrushPreview = show;
        invalidate();
    }

    public void setComparingOriginal(boolean comparing) {
        if (this.comparingOriginal != comparing) {
            this.comparingOriginal = comparing;
            invalidate();
        }
    }

    public void setProcessing(boolean processing) {
        this.processing = processing;
        if (processing) {
            animStartMs = SystemClock.uptimeMillis();
        }
        invalidate();
    }

    public void clearMask() {
        if (maskBitmap != null) {
            maskBitmap.eraseColor(Color.TRANSPARENT);
        }
        clearMaskHistory();
        for (AiSmartSegmenter.DetectedPerson p : detectedPeople) {
            p.selected = false;
        }
        hasMaskPixels = false;
        activeLassoView.reset();
        smartStrokeImg.clear();
        if (listener != null) listener.onMaskChanged(false);
        invalidate();
    }

    public boolean hasMask() {
        return hasMaskPixels;
    }

    public Bitmap copyMaskBitmap() {
        if (maskBitmap == null || !hasMaskPixels) return null;
        return maskBitmap.copy(Bitmap.Config.ARGB_8888, false);
    }

    public void release() {
        cancelRevealAnimation();
        clearMaskHistory();
        clearPeopleInternal();
        if (maskBitmap != null) {
            maskBitmap.recycle();
            maskBitmap = null;
            maskCanvas = null;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildMatrix();
    }

    private void rebuildMatrix() {
        if (displayBitmap == null || getWidth() <= 0 || getHeight() <= 0) return;
        float vw = getWidth();
        float vh = getHeight();
        float bw = displayBitmap.getWidth();
        float bh = displayBitmap.getHeight();
        float pad = 10f * dp;
        baseScale = Math.min((vw - pad * 2f) / bw, (vh - pad * 2f) / bh);
        float totalScale = baseScale * userScale;

        drawMatrix.reset();
        drawMatrix.postTranslate(-bw * 0.5f, -bh * 0.5f);
        drawMatrix.postScale(totalScale, totalScale);
        drawMatrix.postTranslate(vw * 0.5f + panX, vh * 0.5f + panY);
        drawMatrix.invert(invMatrix);
    }

    private void clampPan() {
        if (displayBitmap == null) return;
        float totalScale = baseScale * userScale;
        float maxX = Math.max(0f, (displayBitmap.getWidth() * totalScale - getWidth()) * 0.5f + 40f * dp);
        float maxY = Math.max(0f, (displayBitmap.getHeight() * totalScale - getHeight()) * 0.5f + 40f * dp);
        if (userScale <= 1.02f) {
            panX = 0f;
            panY = 0f;
        } else {
            panX = Math.max(-maxX, Math.min(maxX, panX));
            panY = Math.max(-maxY, Math.min(maxY, panY));
        }
    }

    private float[] viewToImage(float vx, float vy) {
        float[] pt = new float[]{vx, vy};
        invMatrix.mapPoints(pt);
        return pt;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (displayBitmap == null || processing) return false;
        scaleDetector.onTouchEvent(event);

        int action = event.getActionMasked();
        int count = event.getPointerCount();
        if (count > 1) {
            multiTouchActive = true;
            isDragging = false;
            activeTouchViewX = -1f;
            activeTouchViewY = -1f;
            activeLassoView.reset();
            smartStrokeImg.clear();
            invalidate();
            return true;
        }

        float vx = event.getX();
        float vy = event.getY();

        if (splitCompareMode && originalBitmap != null && !originalBitmap.isRecycled()) {
            RectF imgRect = new RectF(0f, 0f, displayBitmap.getWidth(), displayBitmap.getHeight());
            drawMatrix.mapRect(imgRect);
            float imgW = Math.max(1f, imgRect.width());
            if (action == MotionEvent.ACTION_DOWN) {
                multiTouchActive = false;
                draggingSplitHandle = true;
                splitFraction = Math.max(0.02f, Math.min(0.98f, (vx - imgRect.left) / imgW));
                HapticEngine.playDockTick(getContext(), this);
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_MOVE && draggingSplitHandle && !multiTouchActive) {
                splitFraction = Math.max(0.02f, Math.min(0.98f, (vx - imgRect.left) / imgW));
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                draggingSplitHandle = false;
                multiTouchActive = false;
                invalidate();
                return true;
            }
            return true;
        }

        float[] imgPt = viewToImage(vx, vy);
        float ix = imgPt[0];
        float iy = imgPt[1];

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                multiTouchActive = false;
                if (ix < -30 || iy < -30 || ix > displayBitmap.getWidth() + 30 || iy > displayBitmap.getHeight() + 30) {
                    return true;
                }
                isDragging = true;
                lastImgX = ix;
                lastImgY = iy;
                lastViewX = vx;
                lastViewY = vy;
                activeTouchViewX = vx;
                activeTouchViewY = vy;

                if (currentMode == MODE_SMART) {
                    smartStrokeImg.clear();
                    smartStrokeImg.add(new float[]{ix, iy});
                    activeLassoView.reset();
                    activeLassoView.moveTo(vx, vy);
                } else if (currentMode == MODE_BRUSH && maskCanvas != null) {
                    snapshotMaskForUndo();
                    float strokeImgPx = (brushDp * dp) / Math.max(0.05f, baseScale * userScale);
                    Paint p = brushEraseMask ? maskTrimPaint : brushPaint;
                    p.setStrokeWidth(strokeImgPx);
                    activePathImg.reset();
                    activePathImg.moveTo(ix, iy);
                    maskCanvas.drawPoint(ix, iy, p);
                    if (!brushEraseMask) {
                        hasMaskPixels = true;
                        if (listener != null) listener.onMaskChanged(true);
                    }
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (multiTouchActive || !isDragging) return true;
                activeTouchViewX = vx;
                activeTouchViewY = vy;

                if (currentMode == MODE_SMART) {
                    float dist = (float) Math.hypot(vx - lastViewX, vy - lastViewY);
                    if (dist >= 4f * dp) {
                        activeLassoView.quadTo(lastViewX, lastViewY, (lastViewX + vx) * 0.5f, (lastViewY + vy) * 0.5f);
                        smartStrokeImg.add(new float[]{ix, iy});
                        lastViewX = vx;
                        lastViewY = vy;
                    }
                } else if (currentMode == MODE_BRUSH && maskCanvas != null) {
                    float strokeImgPx = (brushDp * dp) / Math.max(0.05f, baseScale * userScale);
                    Paint p = brushEraseMask ? maskTrimPaint : brushPaint;
                    p.setStrokeWidth(strokeImgPx);
                    float midX = (lastImgX + ix) * 0.5f;
                    float midY = (lastImgY + iy) * 0.5f;
                    activePathImg.quadTo(lastImgX, lastImgY, midX, midY);
                    maskCanvas.drawPath(activePathImg, p);
                    activePathImg.reset();
                    activePathImg.moveTo(midX, midY);
                    lastImgX = ix;
                    lastImgY = iy;
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean wasDragging = isDragging && !multiTouchActive;
                isDragging = false;
                activeTouchViewX = -1f;
                activeTouchViewY = -1f;

                if (wasDragging) {
                    if (currentMode == MODE_SMART) {
                        List<float[]> ptsCopy = new ArrayList<float[]>(smartStrokeImg);
                        activeLassoView.reset();
                        smartStrokeImg.clear();
                        rippleViewX = vx;
                        rippleViewY = vy;
                        rippleStartMs = SystemClock.uptimeMillis();
                        if (listener != null && !ptsCopy.isEmpty()) {
                            listener.onSmartStrokeCompleted(ptsCopy);
                        }
                    } else if (currentMode == MODE_PEOPLE) {
                        handlePersonTap(ix, iy);
                    } else if (currentMode == MODE_BRUSH) {
                        if (brushEraseMask) {
                            hasMaskPixels = checkAnyMaskPixels();
                            if (listener != null) listener.onMaskChanged(hasMaskPixels);
                        } else if (listener != null && hasMaskPixels) {
                            listener.onBrushStrokeCompleted(true);
                        }
                    }
                }
                multiTouchActive = false;
                invalidate();
                return true;
        }
        return true;
    }

    private void handlePersonTap(float ix, float iy) {
        if (detectedPeople.isEmpty()) return;
        // Prefer hitting an actual mask pixel first, fallback to smallest containing bbox
        AiSmartSegmenter.DetectedPerson hit = null;
        float bestArea = Float.MAX_VALUE;
        for (AiSmartSegmenter.DetectedPerson p : detectedPeople) {
            if (p.boxImg == null) continue;
            if (p.boxImg.contains(ix, iy)) {
                float area = p.boxImg.width() * p.boxImg.height();
                if (area < bestArea) {
                    bestArea = area;
                    hit = p;
                }
            }
        }
        if (hit != null) {
            hit.selected = !hit.selected;
            HapticEngine.playClick(getContext(), this);
            rebuildMaskFromSelectedPeople();
            if (listener != null) {
                listener.onPersonToggled(getSelectedPeopleCount());
            }
            invalidate();
        }
    }

    private boolean checkAnyMaskPixels() {
        if (maskBitmap == null) return false;
        int w = maskBitmap.getWidth();
        int h = maskBitmap.getHeight();
        int step = Math.max(4, Math.min(w, h) / 64);
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                if ((maskBitmap.getPixel(x, y) >>> 24) > 20) return true;
            }
        }
        return false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (displayBitmap == null || displayBitmap.isRecycled()) return;

        Bitmap activeBmp = (comparingOriginal && originalBitmap != null && !originalBitmap.isRecycled())
                ? originalBitmap
                : displayBitmap;

        Paint imgPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        if (splitCompareMode && originalBitmap != null && !originalBitmap.isRecycled()) {
            RectF imgRect = new RectF(0f, 0f, displayBitmap.getWidth(), displayBitmap.getHeight());
            drawMatrix.mapRect(imgRect);
            float splitX = imgRect.left + imgRect.width() * splitFraction;

            // Left half: Original ("ДО")
            int scL = canvas.save();
            canvas.clipRect(imgRect.left, imgRect.top, splitX, imgRect.bottom);
            canvas.drawBitmap(originalBitmap, drawMatrix, imgPaint);
            canvas.restoreToCount(scL);

            // Right half: Processed Result ("ПОСЛЕ")
            int scR = canvas.save();
            canvas.clipRect(splitX, imgRect.top, imgRect.right, imgRect.bottom);
            canvas.drawBitmap(displayBitmap, drawMatrix, imgPaint);
            canvas.restoreToCount(scR);

            // Vertical divider line + circular draggable handle
            float clampedTop = Math.max(0f, imgRect.top);
            float clampedBot = Math.min(getHeight(), imgRect.bottom);
            canvas.drawLine(splitX, clampedTop, splitX, clampedBot, splitLinePaint);
            float handleCy = (clampedTop + clampedBot) * 0.5f;
            float handleR = (draggingSplitHandle ? 21f : 18f) * dp;
            canvas.drawCircle(splitX, handleCy, handleR, splitHandleBgPaint);
            canvas.drawCircle(splitX, handleCy, handleR, splitHandleRingPaint);
            canvas.drawText("◀ ▶", splitX, handleCy + 4.2f * dp, splitArrowPaint);

            // Crisp "ДО" / "ПОСЛЕ" badges inside image bounds
            float tagY = clampedTop + 14f * dp;
            float tagH = 24f * dp;
            float tagW = (L10n.isEnglish() ? 66f : 54f) * dp;
            if (splitX - imgRect.left > tagW + 14f * dp) {
                float lx = Math.max(10f * dp, imgRect.left + 10f * dp);
                canvas.drawRoundRect(new RectF(lx, tagY, lx + tagW, tagY + tagH), 99f * dp, 99f * dp, compareTagBgPaint);
                compareTagTxtPaint.setColor(0xFFE2E8F0);
                canvas.drawText(L10n.tr("ДО"), lx + tagW * 0.5f, tagY + 16f * dp, compareTagTxtPaint);
            }
            if (imgRect.right - splitX > tagW + 14f * dp) {
                float rx = Math.min(getWidth() - tagW - 10f * dp, imgRect.right - tagW - 10f * dp);
                canvas.drawRoundRect(new RectF(rx, tagY, rx + tagW, tagY + tagH), 99f * dp, 99f * dp, compareTagBgPaint);
                compareTagTxtPaint.setColor(EliteUiComponents.COL_CYAN_ICE);
                canvas.drawText(L10n.tr("ПОСЛЕ"), rx + tagW * 0.5f, tagY + 16f * dp, compareTagTxtPaint);
            }
            return;
        }

        if (revealFromBitmap != null && !revealFromBitmap.isRecycled() && revealAlpha < 1f && !comparingOriginal) {
            // Smooth crossfade reveal from previous photo to cleaned photo!
            canvas.drawBitmap(revealFromBitmap, drawMatrix, imgPaint);
            imgPaint.setAlpha(Math.round(revealAlpha * 255f));
            canvas.drawBitmap(activeBmp, drawMatrix, imgPaint);
        } else {
            canvas.drawBitmap(activeBmp, drawMatrix, imgPaint);
        }

        // 1. Living Iridescent Shimmering Mask Overlay (Vivo OriginOS style!)
        boolean needAnimFrame = false;
        if (!comparingOriginal && maskBitmap != null && hasMaskPixels) {
            long now = SystemClock.uptimeMillis();
            float tSec = (now - animStartMs) * 0.001f;
            int save = canvas.saveLayer(0, 0, getWidth(), getHeight(), null);

            // Base mask tint adapted to Studio mode (Erase=Cyan, Scene Keep=Emerald, Replace=Violet)
            int pulseAlpha = processing
                    ? (140 + (int) (45f * Math.sin(tSec * 6.5f)))
                    : (116 + (int) (22f * Math.sin(tSec * 3.0f)));
            int baseColor;
            int[] sheenColors;
            if (maskTintMode == MASK_TINT_KEEP) {
                baseColor = Color.argb(pulseAlpha, 50, 213, 131);
                sheenColors = new int[]{0x0032D583, 0x9932D583, 0xAA67E8F9, 0x7738BDF8, 0x0032D583};
            } else if (maskTintMode == MASK_TINT_REPLACE) {
                baseColor = Color.argb(pulseAlpha, 168, 85, 247);
                sheenColors = new int[]{0x00A855F7, 0x99C084FC, 0xAAEC4899, 0x7767E8F9, 0x00A855F7};
            } else {
                baseColor = Color.argb(pulseAlpha, 56, 189, 248);
                sheenColors = new int[]{0x0067E8F9, 0x9967E8F9, 0xAA818CF8, 0x77C084FC, 0x0067E8F9};
            }
            maskShimmerPaint.setColorFilter(new PorterDuffColorFilter(baseColor, PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(maskBitmap, drawMatrix, maskShimmerPaint);

            // Iridescent moving sheen clipped to mask via SRC_ATOP
            Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            sheenPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
            float diag = Math.max(getWidth(), getHeight());
            float shift = ((tSec * (processing ? 420f : 150f)) % (diag * 1.4f)) - diag * 0.2f;
            sheenPaint.setShader(new LinearGradient(
                    shift - diag * 0.35f, 0f,
                    shift + diag * 0.35f, diag * 0.45f,
                    sheenColors,
                    new float[]{0f, 0.30f, 0.50f, 0.72f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRect(0, 0, getWidth(), getHeight(), sheenPaint);

            // Sparkling OriginOS nebula stars inside masked region while AI computes!
            if (processing) {
                Paint starClip = new Paint(Paint.ANTI_ALIAS_FLAG);
                starClip.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
                for (int i = 0; i < starX.length; i++) {
                    float twinkle = 0.5f + 0.5f * (float) Math.sin(tSec * 5.2f + starPhase[i]);
                    int a = (int) (twinkle * 245f);
                    starClip.setColor(Color.argb(a, 224, 248, 255));
                    float sx = starX[i] * getWidth();
                    float sy = starY[i] * getHeight();
                    float r = starSize[i] * (0.6f + 0.6f * twinkle);
                    canvas.drawCircle(sx, sy, r, starClip);
                }
            }

            canvas.restoreToCount(save);
            needAnimFrame = true;
        } else if (!comparingOriginal && processing) {
            // Full-frame cosmic shimmer & nebula stars during STUDIO_STYLE full-photo generation!
            long now = SystemClock.uptimeMillis();
            float tSec = (now - animStartMs) * 0.001f;
            RectF imgRect = new RectF(0f, 0f, displayBitmap.getWidth(), displayBitmap.getHeight());
            drawMatrix.mapRect(imgRect);
            int save = canvas.save();
            canvas.clipRect(imgRect);
            float diag = Math.max(imgRect.width(), imgRect.height());
            float shift = ((tSec * 380f) % (diag * 1.6f)) - diag * 0.3f;
            Paint fullSheen = new Paint(Paint.ANTI_ALIAS_FLAG);
            fullSheen.setShader(new LinearGradient(
                    imgRect.left + shift - diag * 0.4f, imgRect.top,
                    imgRect.left + shift + diag * 0.4f, imgRect.bottom,
                    new int[]{0x220B1120, 0x558B5CF6, 0x6638BDF8, 0x44EC4899, 0x220B1120},
                    new float[]{0f, 0.28f, 0.50f, 0.75f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRect(imgRect, fullSheen);
            for (int i = 0; i < starX.length; i++) {
                float twinkle = 0.5f + 0.5f * (float) Math.sin(tSec * 5.4f + starPhase[i]);
                particlePaint.setColor(Color.argb((int) (twinkle * 240f), 228, 246, 255));
                float sx = imgRect.left + starX[i] * imgRect.width();
                float sy = imgRect.top + starY[i] * imgRect.height();
                float r = starSize[i] * (0.6f + 0.7f * twinkle);
                canvas.drawCircle(sx, sy, r, particlePaint);
            }
            canvas.restoreToCount(save);
            needAnimFrame = true;
        }

        // 1b. Subtle Face-Lock indicator oval in STUDIO_STYLE mode
        if (!comparingOriginal && !processing && currentMode == MODE_VIEW_ONLY && faceLockOverlayImg != null) {
            RectF fv = new RectF(faceLockOverlayImg);
            drawMatrix.mapRect(fv);
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeWidth(2f * dp);
            fp.setColor(0xAA67E8F9);
            fp.setPathEffect(new DashPathEffect(new float[]{6f * dp, 4f * dp}, 0f));
            canvas.drawOval(fv, fp);
        }

        // 2. Passers-by badges & protected main-subject subtle outline (MODE_PEOPLE)
        if (!comparingOriginal && currentMode == MODE_PEOPLE && !detectedPeople.isEmpty()) {
            for (AiSmartSegmenter.DetectedPerson dpObj : detectedPeople) {
                if (dpObj.boxImg == null) continue;
                RectF vr = new RectF(dpObj.boxImg);
                drawMatrix.mapRect(vr);
                if (!dpObj.selected) {
                    canvas.drawRoundRect(vr, 10f * dp, 10f * dp, personKeepPaint);
                }
                // Floating circular toggle pill at top-center of person
                float bx = vr.centerX();
                float by = Math.max(22f * dp, vr.top + 18f * dp);
                badgeBgPaint.setColor(dpObj.selected ? 0xE60EA5E9 : 0xCC1E293B);
                canvas.drawCircle(bx, by, 13f * dp, badgeBgPaint);
                canvas.drawCircle(bx, by, 13f * dp, cursorRingPaint);
                badgeTxtPaint.setColor(dpObj.selected ? Color.WHITE : 0xFFCBD5E1);
                canvas.drawText(dpObj.selected ? "✕" : "+", bx, by + 4f * dp, badgeTxtPaint);
            }
        }

        // 3. Live Luminous Lasso Ribbon (MODE_SMART dragging)
        if (!comparingOriginal && currentMode == MODE_SMART && !activeLassoView.isEmpty()) {
            canvas.drawPath(activeLassoView, lassoGlowPaint);
            canvas.drawPath(activeLassoView, lassoCorePaint);
        }

        // 4. Tap Ripple feedback (MODE_SMART tap)
        if (rippleStartMs > 0L) {
            long age = SystemClock.uptimeMillis() - rippleStartMs;
            if (age < 480L) {
                float prog = age / 480f;
                float r = (10f + prog * 46f) * dp;
                int a = (int) ((1f - prog) * 230f);
                ripplePaint.setColor(Color.argb(a, 103, 232, 249));
                canvas.drawCircle(rippleViewX, rippleViewY, r, ripplePaint);
                needAnimFrame = true;
            } else {
                rippleStartMs = 0L;
            }
        }

        // 5. Live Brush Cursor Preview (MODE_BRUSH)
        if (!comparingOriginal && !processing && currentMode == MODE_BRUSH) {
            float radiusView = (brushDp * dp) * 0.5f;
            cursorRingPaint.setColor(brushEraseMask ? 0xF0F5A524 : 0xE867E8F9);
            cursorFillPaint.setColor(brushEraseMask ? 0x30F5A524 : 0x3067E8F9);
            if (showCenterBrushPreview) {
                float cx = getWidth() * 0.5f;
                float cy = getHeight() * 0.5f;
                canvas.drawCircle(cx, cy, radiusView, cursorFillPaint);
                canvas.drawCircle(cx, cy, radiusView, cursorRingPaint);
            } else if (activeTouchViewX >= 0f && activeTouchViewY >= 0f) {
                canvas.drawCircle(activeTouchViewX, activeTouchViewY, radiusView, cursorFillPaint);
                canvas.drawCircle(activeTouchViewX, activeTouchViewY, radiusView, cursorRingPaint);
            }
        }

        // 6. "ОРИГИНАЛ" floating pill while holding Compare
        if (comparingOriginal) {
            float pillW = 104f * dp;
            float pillH = 28f * dp;
            float left = (getWidth() - pillW) * 0.5f;
            float top = 16f * dp;
            canvas.drawRoundRect(new RectF(left, top, left + pillW, top + pillH), 99f * dp, 99f * dp, compareTagBgPaint);
            canvas.drawText(L10n.tr("ОРИГИНАЛ"), getWidth() * 0.5f, top + 18.5f * dp, compareTagTxtPaint);
        }

        if (needAnimFrame) {
            postInvalidateOnAnimation();
        }
    }
}
