package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/**
 * Custom silky 120Hz Canvas-rendered keyboard supporting Russian (ЙЦУКЕН), English (QWERTY),
 * Symbols, Emoji & Anime Kaomoji, Spacebar Cursor Trackpad, Hold-to-Delete Backspace,
 * 6 themes (Liquid Glass, Anime, Sakura, Mecha, Shinobi, Custom Photo), and Chibi Anime mascots.
 * Works both inside KaiKeyboardService (real system IME) and as a live interactive preview in Style Studio.
 */
final class KaiKeyboardView extends View {
    interface Listener {
        void onText(String text);
        void onBackspace();
        void onEnter();
        void onMoveCursor(int delta);
        void onPaste();
        void onOpenSettings();
        void onShowImePicker();
        void onHide();
    }

    private static final int MODE_ALPHA = 0;
    private static final int MODE_SYM1 = 1;
    private static final int MODE_SYM2 = 2;
    private static final int MODE_EMOJI = 3;

    private static final int SHIFT_OFF = 0;
    private static final int SHIFT_ONCE = 1;
    private static final int SHIFT_CAPS = 2;

    private static final int CODE_TEXT = 0;
    private static final int CODE_SHIFT = -1;
    private static final int CODE_BACKSPACE = -2;
    private static final int CODE_SYM = -3;
    private static final int CODE_LANG = -4;
    private static final int CODE_SPACE = -5;
    private static final int CODE_ENTER = -6;
    private static final int CODE_SYM_MORE = -7;
    private static final int CODE_TB_LANG = -10;
    private static final int CODE_TB_EMOJI = -11;
    private static final int CODE_TB_PASTE = -12;
    private static final int CODE_TB_THEME = -13;
    private static final int CODE_TB_SETTINGS = -14;
    private static final int CODE_TB_HIDE = -15;

    private static final String[] RU_R1 = {"й","ц","у","к","е","н","г","ш","щ","з","х"};
    private static final String[] RU_R2 = {"ф","ы","в","а","п","р","о","л","д","ж","э"};
    private static final String[] RU_R3 = {"я","ч","с","м","и","т","ь","б","ю"};

    private static final String[] EN_R1 = {"q","w","e","r","t","y","u","i","o","p"};
    private static final String[] EN_R2 = {"a","s","d","f","g","h","j","k","l"};
    private static final String[] EN_R3 = {"z","x","c","v","b","n","m"};

    private static final String[] NUMS = {"1","2","3","4","5","6","7","8","9","0"};

    private static final String[] SYM1_R1 = {"1","2","3","4","5","6","7","8","9","0"};
    private static final String[] SYM1_R2 = {"@","#","₽","_","&","-","+","(",")","/"};
    private static final String[] SYM1_R3 = {"*","\"","'",":",";","!","?"};

    private static final String[] SYM2_R1 = {"~","`","|","•","√","π","÷","×","§","Δ"};
    private static final String[] SYM2_R2 = {"£","¢","€","¥","^","°","=","{","}","\\"};
    private static final String[] SYM2_R3 = {"%","©","®","™","✓","[","]"};

    private static final String[][] EMOJI_ROWS = {
            {"😀","😂","🥹","😍","😎","🔥","✨","❤️"},
            {"👍","🙏","🤝","🎉","💯","⚡","🌸","🌙"},
            {"🐱","🦊","🐰","🐉","⚔️","🤖","🎮","🎵"},
            {"(◕‿◕✿)","(✧ω✧)","(ง •̀_•́)ง","(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧"},
            {"ʕ•ᴥ•ʔ","(╥﹏╥)","(￣▽￣)ノ","(╯°□°）╯︵ ┻━┻"}
    };

    private static final class Key {
        final RectF rect = new RectF();
        final String label;
        final String alt;
        final int code;
        final boolean fn;
        final boolean accent;
        final boolean toolbar;

        Key(String label, String alt, int code, boolean fn, boolean accent, boolean toolbar) {
            this.label = label;
            this.alt = alt;
            this.code = code;
            this.fn = fn;
            this.accent = accent;
            this.toolbar = toolbar;
        }
    }

    private final List<Key> keys = new ArrayList<>();
    private final float dp;
    private final boolean previewMode;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Listener listener;

    private int themeId;
    private KaiKeyboardPrefs.ThemeSpec spec;
    private int heightMode;
    private boolean showNumRow;
    private boolean hapticEnabled;
    private boolean russian;
    private int mode = MODE_ALPHA;
    private int shift = SHIFT_ONCE;
    private String enterLabel = "↵";
    private int bottomInsetPx;

    private Bitmap bgPhoto;
    private Drawable mascotDrawable;
    private int loadedMascotRes = -1;

    private Key pressedKey;
    private boolean longPressFired;
    private long lastShiftTapMs;
    private float spaceStartX;
    private boolean spaceTracking;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint popPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmpRect = new RectF();

    private final Runnable repeatDelete = new Runnable() {
        @Override public void run() {
            if (pressedKey != null && pressedKey.code == CODE_BACKSPACE) {
                if (listener != null) listener.onBackspace();
                vibrateLight();
                handler.postDelayed(this, 55);
            }
        }
    };

    private final Runnable longPressTask = new Runnable() {
        @Override public void run() {
            if (pressedKey == null) return;
            if (pressedKey.code == CODE_LANG) {
                longPressFired = true;
                vibrateLight();
                if (listener != null) listener.onShowImePicker();
            } else if (pressedKey.code == CODE_TEXT && pressedKey.alt != null) {
                longPressFired = true;
                vibrateLight();
                commitChar(pressedKey.alt);
                pressedKey = null;
                invalidate();
            }
        }
    };

    KaiKeyboardView(Context context, boolean previewMode) {
        super(context);
        this.previewMode = previewMode;
        this.dp = context.getResources().getDisplayMetrics().density;
        strokePaint.setStyle(Paint.Style.STROKE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(AppTypography.medium(context));
        subPaint.setTextAlign(Paint.Align.RIGHT);
        subPaint.setTypeface(AppTypography.regular(context));
        reloadPrefs();
    }

    void setListener(Listener l) {
        this.listener = l;
    }

    void setEnterLabel(String label) {
        String next = (label != null && !label.isEmpty()) ? label : "↵";
        if (!next.equals(enterLabel)) {
            enterLabel = next;
            rebuildKeys();
            invalidate();
        }
    }

    void setAutoShift(boolean upper) {
        if (mode == MODE_ALPHA && shift != SHIFT_CAPS) {
            shift = upper ? SHIFT_ONCE : SHIFT_OFF;
            invalidate();
        }
    }

    void setBottomInsetPx(int px) {
        int clamped = Math.max(0, px);
        if (clamped != bottomInsetPx) {
            bottomInsetPx = clamped;
            requestLayout();
        }
    }

    void reloadPrefs() {
        Context c = getContext();
        themeId = KaiKeyboardPrefs.theme(c);
        spec = KaiKeyboardPrefs.spec(themeId);
        heightMode = KaiKeyboardPrefs.heightMode(c);
        showNumRow = KaiKeyboardPrefs.numberRow(c);
        hapticEnabled = KaiKeyboardPrefs.haptic(c);
        russian = KaiKeyboardPrefs.isRussian(c);

        if (bgPhoto != null) {
            bgPhoto.recycle();
            bgPhoto = null;
        }
        if (themeId == KaiKeyboardPrefs.THEME_PHOTO && KaiKeyboardPrefs.hasCustomPhoto(c)) {
            bgPhoto = KaiKeyboardPrefs.loadCustomPhoto(c);
        }

        int mRes = KaiKeyboardPrefs.mascotDrawable(c, themeId);
        if (mRes != loadedMascotRes) {
            loadedMascotRes = mRes;
            mascotDrawable = mRes != 0 ? c.getDrawable(mRes) : null;
        }
        rebuildKeys();
        requestLayout();
        invalidate();
    }

    private int rowHeightPx() {
        float base = heightMode == 0 ? 42f : (heightMode == 2 ? 54f : 48f);
        if (previewMode) base *= 0.80f;
        return Math.round(base * dp);
    }

    private int toolbarHeightPx() {
        return Math.round((previewMode ? 30f : 38f) * dp);
    }

    private int numRowHeightPx() {
        return Math.round((previewMode ? 28f : 36f) * dp);
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        if (w <= 0 || MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            w = getResources().getDisplayMetrics().widthPixels;
        }
        int rows = 4;
        int h = toolbarHeightPx()
                + (showNumRow && mode == MODE_ALPHA ? numRowHeightPx() : 0)
                + rows * rowHeightPx()
                + Math.round(12f * dp)
                + (previewMode ? 0 : bottomInsetPx);
        setMeasuredDimension(w, h);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildKeys();
    }

    private void rebuildKeys() {
        keys.clear();
        int w = getWidth();
        if (w <= 0) return;
        float padX = 4f * dp;
        float gapX = 4f * dp;
        float gapY = 5f * dp;
        float y = 2f * dp;

        // 1. Top utility toolbar
        float tbH = toolbarHeightPx();
        String[] tbLabels = {russian ? "RU" : "EN", mode == MODE_EMOJI ? "АБВ" : "☺", "📋", "🎨", "⚙", "⌄"};
        int[] tbCodes = {CODE_TB_LANG, CODE_TB_EMOJI, CODE_TB_PASTE, CODE_TB_THEME, CODE_TB_SETTINGS, CODE_TB_HIDE};
        float tbW = (w - padX * 2f) / tbLabels.length;
        for (int i = 0; i < tbLabels.length; i++) {
            Key k = new Key(tbLabels[i], null, tbCodes[i], true, false, true);
            k.rect.set(padX + i * tbW + 2f * dp, y + 2f * dp, padX + (i + 1) * tbW - 2f * dp, y + tbH - 2f * dp);
            keys.add(k);
        }
        y += tbH + 2f * dp;

        float rh = rowHeightPx();

        if (mode == MODE_EMOJI) {
            float totalH = (showNumRow ? 0 : 0) + 4f * rh;
            float eRowH = (totalH - rh) / 4f;
            // First 4 rows of emojis & kaomoji
            for (int r = 0; r < 4; r++) {
                String[] row = EMOJI_ROWS[r];
                addEvenRow(row, null, y, eRowH, padX, gapX, gapY, false);
                y += eRowH;
            }
            // Bottom row: return to letters + kaomoji + backspace + enter
            addBottomRow(w, y, rh, padX, gapX, gapY);
            return;
        }

        // Optional number row on letter mode
        if (showNumRow && mode == MODE_ALPHA) {
            float nh = numRowHeightPx();
            addEvenRow(NUMS, null, y, nh, padX, gapX, 3f * dp, false);
            y += nh;
        }

        if (mode == MODE_ALPHA) {
            if (russian) {
                String[] alt1 = {"1","2","3","4","ё","6","7","8","9","0","ъ"};
                addEvenRow(RU_R1, alt1, y, rh, padX, gapX, gapY, false);
                y += rh;
                addEvenRow(RU_R2, null, y, rh, padX, gapX, gapY, false);
                y += rh;
                addShiftRow(w, y, rh, padX, gapX, gapY, RU_R3, new String[]{null,null,null,null,null,null,"ъ",null,null});
                y += rh;
            } else {
                addEvenRow(EN_R1, NUMS, y, rh, padX, gapX, gapY, false);
                y += rh;
                addEvenRow(EN_R2, null, y, rh, padX + w * 0.045f, gapX, gapY, false);
                y += rh;
                addShiftRow(w, y, rh, padX, gapX, gapY, EN_R3, null);
                y += rh;
            }
        } else {
            String[] r1 = mode == MODE_SYM1 ? SYM1_R1 : SYM2_R1;
            String[] r2 = mode == MODE_SYM1 ? SYM1_R2 : SYM2_R2;
            String[] r3 = mode == MODE_SYM1 ? SYM1_R3 : SYM2_R3;
            addEvenRow(r1, null, y, rh, padX, gapX, gapY, false);
            y += rh;
            addEvenRow(r2, null, y, rh, padX, gapX, gapY, false);
            y += rh;
            addSymThirdRow(w, y, rh, padX, gapX, gapY, r3);
            y += rh;
        }

        addBottomRow(w, y, rh, padX, gapX, gapY);
    }

    private void addEvenRow(String[] labels, String[] alts, float y, float h,
                            float padX, float gapX, float gapY, boolean fn) {
        int n = labels.length;
        float avail = getWidth() - padX * 2f - gapX * (n - 1);
        float kw = avail / n;
        float x = padX;
        for (int i = 0; i < n; i++) {
            String alt = (alts != null && i < alts.length) ? alts[i] : null;
            Key k = new Key(labels[i], alt, CODE_TEXT, fn, false, false);
            k.rect.set(x, y + gapY * 0.5f, x + kw, y + h - gapY * 0.5f);
            keys.add(k);
            x += kw + gapX;
        }
    }

    private void addShiftRow(int w, float y, float h, float padX, float gapX, float gapY,
                             String[] letters, String[] alts) {
        float sideW = w * (russian ? 0.105f : 0.135f);
        float x = padX;
        Key sh = new Key("⇧", null, CODE_SHIFT, true, false, false);
        sh.rect.set(x, y + gapY * 0.5f, x + sideW, y + h - gapY * 0.5f);
        keys.add(sh);
        x += sideW + gapX;

        int n = letters.length;
        float midAvail = w - padX * 2f - sideW * 2f - gapX * (n + 1);
        float kw = midAvail / n;
        for (int i = 0; i < n; i++) {
            String alt = (alts != null && i < alts.length) ? alts[i] : null;
            Key k = new Key(letters[i], alt, CODE_TEXT, false, false, false);
            k.rect.set(x, y + gapY * 0.5f, x + kw, y + h - gapY * 0.5f);
            keys.add(k);
            x += kw + gapX;
        }
        Key bs = new Key("⌫", null, CODE_BACKSPACE, true, false, false);
        bs.rect.set(w - padX - sideW, y + gapY * 0.5f, w - padX, y + h - gapY * 0.5f);
        keys.add(bs);
    }

    private void addSymThirdRow(int w, float y, float h, float padX, float gapX, float gapY, String[] syms) {
        float sideW = w * 0.145f;
        float x = padX;
        Key more = new Key(mode == MODE_SYM1 ? "=\\<" : "?123", null, CODE_SYM_MORE, true, false, false);
        more.rect.set(x, y + gapY * 0.5f, x + sideW, y + h - gapY * 0.5f);
        keys.add(more);
        x += sideW + gapX;

        int n = syms.length;
        float midAvail = w - padX * 2f - sideW * 2f - gapX * (n + 1);
        float kw = midAvail / n;
        for (int i = 0; i < n; i++) {
            Key k = new Key(syms[i], null, CODE_TEXT, false, false, false);
            k.rect.set(x, y + gapY * 0.5f, x + kw, y + h - gapY * 0.5f);
            keys.add(k);
            x += kw + gapX;
        }
        Key bs = new Key("⌫", null, CODE_BACKSPACE, true, false, false);
        bs.rect.set(w - padX - sideW, y + gapY * 0.5f, w - padX, y + h - gapY * 0.5f);
        keys.add(bs);
    }

    private void addBottomRow(int w, float y, float h, float padX, float gapX, float gapY) {
        float[] weights = {1.35f, 1.05f, 0.90f, 3.85f, 0.90f, 1.55f};
        float sum = 0f;
        for (float v : weights) sum += v;
        float avail = w - padX * 2f - gapX * (weights.length - 1);
        float x = padX;
        String symLbl = mode == MODE_ALPHA ? "?123" : (russian ? "АБВ" : "ABC");
        String spLbl = "Kai · " + (russian ? "Русский" : "English");

        Key[] row = {
                new Key(symLbl, null, CODE_SYM, true, false, false),
                new Key("🌐", null, CODE_LANG, true, false, false),
                new Key(",", null, CODE_TEXT, true, false, false),
                new Key(spLbl, null, CODE_SPACE, false, false, false),
                new Key(".", null, CODE_TEXT, true, false, false),
                new Key(enterLabel, null, CODE_ENTER, false, true, false)
        };
        for (int i = 0; i < row.length; i++) {
            float kw = avail * (weights[i] / sum);
            row[i].rect.set(x, y + gapY * 0.5f, x + kw, y + h - gapY * 0.5f);
            keys.add(row[i]);
            x += kw + gapX;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        // 1. Keyboard Backdrop (Custom Photo or Themed Gradient)
        if (bgPhoto != null && !bgPhoto.isRecycled()) {
            float sc = Math.max((float) w / bgPhoto.getWidth(), (float) h / bgPhoto.getHeight());
            float dw = bgPhoto.getWidth() * sc, dh = bgPhoto.getHeight() * sc;
            tmpRect.set((w - dw) * 0.5f, (h - dh) * 0.5f, (w + dw) * 0.5f, (h + dh) * 0.5f);
            canvas.drawBitmap(bgPhoto, null, tmpRect, bgPaint);
            bgPaint.setShader(null);
            bgPaint.setColor(0x90060912);
            canvas.drawRect(0, 0, w, h, bgPaint);
        } else {
            bgPaint.setShader(new LinearGradient(0, 0, w * 0.25f, h,
                    spec.bgTop, spec.bgBot, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, bgPaint);
            bgPaint.setShader(null);
        }

        // Subtle top hairline divider
        bgPaint.setColor(spec.keyStroke);
        canvas.drawRect(0, 0, w, Math.max(1f, dp * 0.8f), bgPaint);

        // Top toolbar background strip
        bgPaint.setColor(spec.toolbarBg);
        canvas.drawRect(0, 0, w, toolbarHeightPx() + 2f * dp, bgPaint);

        // 2. Soft Chibi Anime Mascot watermark shining gently through frosted translucent keys!
        if (mascotDrawable != null) {
            int mSize = Math.round(Math.min(w * 0.44f, (h - toolbarHeightPx()) * 0.86f));
            int mx = w - mSize - Math.round(8f * dp);
            int my = h - mSize - (previewMode ? 0 : bottomInsetPx) + Math.round(6f * dp);
            mascotDrawable.setAlpha(themeId == KaiKeyboardPrefs.THEME_SAKURA ? 150 : 138);
            mascotDrawable.setBounds(mx, my, mx + mSize, my + mSize);
            mascotDrawable.draw(canvas);
            mascotDrawable.setAlpha(255);
        }

        // 3. Draw every key with crisp glass bevel
        float radius = (previewMode ? 7f : 9f) * dp;
        strokePaint.setStrokeWidth(Math.max(1f, 0.85f * dp));

        for (Key k : keys) {
            boolean isPressed = (k == pressedKey);
            if (k.toolbar) {
                if (isPressed || (k.code == CODE_TB_EMOJI && mode == MODE_EMOJI)) {
                    keyPaint.setColor(spec.keyPressed);
                    canvas.drawRoundRect(k.rect, radius * 0.85f, radius * 0.85f, keyPaint);
                }
                textPaint.setColor(k.code == CODE_TB_LANG ? spec.accentFill : spec.subInk);
                textPaint.setTextSize((previewMode ? 11.5f : 14f) * dp);
                drawCenteredText(canvas, k.label, k.rect, textPaint);
                continue;
            }

            boolean shiftLit = (k.code == CODE_SHIFT && shift != SHIFT_OFF);
            int fill = k.accent ? (isPressed ? spec.accentPressed : spec.accentFill)
                    : (isPressed ? spec.keyPressed : (shiftLit ? spec.accentFill : (k.fn ? spec.fnFill : spec.keyFill)));
            keyPaint.setColor(fill);
            canvas.drawRoundRect(k.rect, radius, radius, keyPaint);

            strokePaint.setColor(k.accent ? 0x55FFFFFF : spec.keyStroke);
            canvas.drawRoundRect(k.rect, radius, radius, strokePaint);

            // Key label
            String txt = k.label;
            if (k.code == CODE_SHIFT) {
                txt = shift == SHIFT_CAPS ? "⇪" : "⇧";
            } else if (k.code == CODE_TEXT && mode == MODE_ALPHA && shift != SHIFT_OFF && txt.length() == 1) {
                txt = txt.toUpperCase(java.util.Locale.ROOT);
            }
            int ink = (k.accent || shiftLit) ? spec.accentInk
                    : (k.code == CODE_SPACE ? spec.subInk : spec.textInk);
            textPaint.setColor(ink);
            float sz;
            if (k.code == CODE_SPACE) sz = (previewMode ? 10.5f : 12.5f) * dp;
            else if (txt.length() > 3) sz = (previewMode ? 9.5f : 12f) * dp;
            else if (txt.length() > 1) sz = (previewMode ? 10.5f : 13.5f) * dp;
            else sz = (previewMode ? 14f : (russian ? 17.5f : 19f)) * dp;
            textPaint.setTextSize(sz);
            drawCenteredText(canvas, txt, k.rect, textPaint);

            // Subtle alt hint in top-right corner of key (e.g., ё / ъ / digits)
            if (k.alt != null && mode == MODE_ALPHA) {
                subPaint.setColor(spec.subInk);
                subPaint.setTextSize((previewMode ? 7.5f : 9.2f) * dp);
                canvas.drawText(k.alt, k.rect.right - 3.5f * dp, k.rect.top + 10.5f * dp, subPaint);
            }
        }

        // 4. Floating Key Preview Bubble above finger!
        if (!previewMode && pressedKey != null && !pressedKey.toolbar && !pressedKey.fn && !pressedKey.accent
                && pressedKey.code == CODE_TEXT && pressedKey.label.length() <= 2) {
            float bw = Math.max(pressedKey.rect.width() * 1.45f, 44f * dp);
            float bh = pressedKey.rect.height() * 1.25f;
            float cx = Math.max(bw * 0.5f + 4f * dp, Math.min(w - bw * 0.5f - 4f * dp, pressedKey.rect.centerX()));
            float by = Math.max(4f * dp, pressedKey.rect.top - bh - 4f * dp);
            tmpRect.set(cx - bw * 0.5f, by, cx + bw * 0.5f, by + bh);
            popPaint.setColor(spec.keyPressed);
            canvas.drawRoundRect(tmpRect, 12f * dp, 12f * dp, popPaint);
            strokePaint.setColor(spec.accentFill);
            canvas.drawRoundRect(tmpRect, 12f * dp, 12f * dp, strokePaint);
            String pv = (mode == MODE_ALPHA && shift != SHIFT_OFF && pressedKey.label.length() == 1)
                    ? pressedKey.label.toUpperCase(java.util.Locale.ROOT) : pressedKey.label;
            textPaint.setColor(spec.textInk);
            textPaint.setTextSize(26f * dp);
            drawCenteredText(canvas, pv, tmpRect, textPaint);
        }
    }

    private void drawCenteredText(Canvas c, String text, RectF r, Paint p) {
        Paint.FontMetrics fm = p.getFontMetrics();
        float cy = r.centerY() - (fm.ascent + fm.descent) * 0.5f;
        c.drawText(text, r.centerX(), cy, p);
    }

    private Key findKey(float x, float y) {
        Key best = null;
        float bestDist = Float.MAX_VALUE;
        for (Key k : keys) {
            if (k.rect.contains(x, y)) return k;
            float dx = Math.max(0f, Math.max(k.rect.left - x, x - k.rect.right));
            float dy = Math.max(0f, Math.max(k.rect.top - y, y - k.rect.bottom));
            float d = dx * dx + dy * dy;
            if (d < bestDist && d < (16f * dp) * (16f * dp)) {
                bestDist = d;
                best = k;
            }
        }
        return best;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        float x = event.getX(), y = event.getY();

        if (action == MotionEvent.ACTION_DOWN) {
            handler.removeCallbacks(repeatDelete);
            handler.removeCallbacks(longPressTask);
            longPressFired = false;
            spaceTracking = false;
            pressedKey = findKey(x, y);
            if (pressedKey != null) {
                vibrateLight();
                if (pressedKey.code == CODE_BACKSPACE) {
                    if (listener != null) listener.onBackspace();
                    handler.postDelayed(repeatDelete, 340);
                } else if (pressedKey.code == CODE_SPACE) {
                    spaceStartX = x;
                } else if (pressedKey.code == CODE_LANG || (pressedKey.code == CODE_TEXT && pressedKey.alt != null)) {
                    handler.postDelayed(longPressTask, 380);
                }
                invalidate();
            }
            return true;
        }

        if (action == MotionEvent.ACTION_MOVE) {
            if (pressedKey != null && pressedKey.code == CODE_SPACE) {
                float dx = x - spaceStartX;
                float step = 16f * dp;
                if (Math.abs(dx) >= step) {
                    spaceTracking = true;
                    int delta = dx > 0 ? 1 : -1;
                    spaceStartX = x;
                    if (listener != null) listener.onMoveCursor(delta);
                    vibrateLight();
                }
                return true;
            }
            if (!longPressFired) {
                Key next = findKey(x, y);
                if (next != pressedKey) {
                    handler.removeCallbacks(repeatDelete);
                    handler.removeCallbacks(longPressTask);
                    pressedKey = next;
                    invalidate();
                }
            }
            return true;
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            handler.removeCallbacks(repeatDelete);
            handler.removeCallbacks(longPressTask);
            Key k = pressedKey;
            pressedKey = null;
            if (action == MotionEvent.ACTION_UP && k != null && !longPressFired) {
                handleRelease(k);
            }
            spaceTracking = false;
            invalidate();
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void handleRelease(Key k) {
        switch (k.code) {
            case CODE_TEXT:
                commitChar(k.label);
                break;
            case CODE_SPACE:
                if (!spaceTracking && listener != null) listener.onText(" ");
                break;
            case CODE_BACKSPACE:
                // Already handled on ACTION_DOWN + repeat
                break;
            case CODE_SHIFT: {
                long now = System.currentTimeMillis();
                if (shift == SHIFT_OFF) shift = SHIFT_ONCE;
                else if (shift == SHIFT_ONCE && (now - lastShiftTapMs) < 380) shift = SHIFT_CAPS;
                else shift = SHIFT_OFF;
                lastShiftTapMs = now;
                break;
            }
            case CODE_SYM:
                mode = (mode == MODE_ALPHA) ? MODE_SYM1 : MODE_ALPHA;
                rebuildKeys();
                requestLayout();
                break;
            case CODE_SYM_MORE:
                mode = (mode == MODE_SYM1) ? MODE_SYM2 : MODE_SYM1;
                rebuildKeys();
                break;
            case CODE_LANG:
            case CODE_TB_LANG:
                russian = !russian;
                KaiKeyboardPrefs.setRussian(getContext(), russian);
                mode = MODE_ALPHA;
                rebuildKeys();
                requestLayout();
                break;
            case CODE_ENTER:
                if (listener != null) listener.onEnter();
                break;
            case CODE_TB_EMOJI:
                mode = (mode == MODE_EMOJI) ? MODE_ALPHA : MODE_EMOJI;
                rebuildKeys();
                requestLayout();
                break;
            case CODE_TB_PASTE:
                if (listener != null) listener.onPaste();
                break;
            case CODE_TB_THEME: {
                int next = (themeId + 1) % (KaiKeyboardPrefs.hasCustomPhoto(getContext()) ? 6 : 5);
                KaiKeyboardPrefs.setTheme(getContext(), next);
                reloadPrefs();
                break;
            }
            case CODE_TB_SETTINGS:
                if (listener != null) listener.onOpenSettings();
                break;
            case CODE_TB_HIDE:
                if (listener != null) listener.onHide();
                break;
        }
    }

    private void commitChar(String raw) {
        if (listener == null || raw == null) return;
        String out = raw;
        if (mode == MODE_ALPHA && shift != SHIFT_OFF && raw.length() == 1) {
            out = raw.toUpperCase(java.util.Locale.ROOT);
            if (shift == SHIFT_ONCE) shift = SHIFT_OFF;
        }
        listener.onText(out);
    }

    private void vibrateLight() {
        if (hapticEnabled) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }
}
